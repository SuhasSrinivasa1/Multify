package com.multify.traderpro.data.repository

import android.content.Context
import com.google.gson.Gson
import com.multify.traderpro.engine.PortfolioShadowPolicy as P
import com.multify.traderpro.engine.NseEquitySessionCalendar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Persistent sampled paper journal, never invokes any order or GTT endpoint. */
@Singleton
class PortfolioShadowResearch @Inject constructor(@ApplicationContext context:Context,
    private val repository:TradingRepository,private val eod:EquityEodResearchRepository,
    private val news:LiveNewsIntelligence) {
    private val prefs=context.getSharedPreferences("portfolio_shadow_v1",Context.MODE_PRIVATE)
    private val gson=Gson()
    private val india=ZoneId.of("Asia/Kolkata")
    data class Row(val holding:PortfolioHoldingPreview,val state:P.State?,val trend:P.Trend?,val candidate:P.Candidate,
        val mark:Double?=null,val markSource:String="Unavailable")
    data class Snapshot(val inventoryAt:Long?,val rows:List<Row>,val cnc:List<String>,val budget:Double,val remainingPaperBudget:Double=0.0)
    private data class DailyCache(val at:Long,val expectedDay:String,val trend:P.Trend?,val close:Pair<String,Double>?)
    private val trends=mutableMapOf<String,DailyCache>()
    @Synchronized fun budget():Double=prefs.getString("step","0")?.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}?:0.0
    @Synchronized fun setBudget(value:Double):Boolean =
        value.isFinite()&&value>=0&&prefs.edit().putString("step",value.toString()).commit()
    // Keep v1 records intact; new model starts prospectively, never replay old levels.
    private fun key(h:PortfolioHoldingPreview)="state_v2_"+h.isin.ifBlank{h.symbol}
    private fun state(h:PortfolioHoldingPreview):P.State?=prefs.getString(key(h),null)?.let{
        runCatching{gson.fromJson(it,P.State::class.java)}.getOrNull()
    }
    /** Explicit research reset after inventory change; never infers a fill or touches broker orders. */
    @Synchronized fun reconcile(symbol:String):Boolean {
        val now=System.currentTimeMillis()
        val inv=repository.portfolioPreview()
        if(inv.inventoryAtMs?.let{now-it in 0L..180_000L}!=true||symbol in inv.cncPositionSymbols)return false
        val h=inv.holdings.singleOrNull{it.symbol==symbol}?:return false
        val old=state(h)?:return false
        if(!old.changed||h.quantity<=0||!h.average.isFinite()||h.average<=0)return false
        // Archive the previous paper cycle and preserve its cost in the current cap.
        val fresh=P.initial(h.average,h.quantity).copy(addedCost=old.addedCost)
        val p=h.price
        val at=h.priceAtMs
        if(p==null||at==null||now-at !in 0L..180_000L||!p.isFinite()||p<=0||
            !NseEquitySessionCalendar.isOpen(ZonedDateTime.now(india)))return false
        val next=((kotlin.math.floor(((p/h.average-1)*100)/10).toInt()+1)*10).coerceAtLeast(10)
        val adopted=P.observe(fresh.copy(nextProfit=next),h.quantity,h.average,p,at)
        return prefs.edit().putString("archive_v2_"+h.isin.ifBlank{h.symbol}+"_"+now,gson.toJson(old))
            .putString(key(h),gson.toJson(adopted)).commit()
    }
    @Synchronized fun cycle():Snapshot {
        val now=System.currentTimeMillis()
        val z=ZonedDateTime.now(india)
        val inv=repository.portfolioPreview()
        val inventoryFresh=inv.inventoryAtMs?.let{now-it in 0L..180_000L}==true
        val market=NseEquitySessionCalendar.isOpen(z)
        val neg=news.snapshot().events.filter{it.liveNews?.sentiment=="NEGATIVE"&&now-it.publishedAtMs in 0L..24*60*60_000L}.map{it.symbol}.toSet()
        val amount=budget()
        val cap=amount*3.0 // conservative research-only total lifetime additions across current holdings
        var remaining=(cap-inv.holdings.sumOf{state(it)?.addedCost?:0.0}).coerceAtLeast(0.0)
        val rows=inv.holdings.map{h->
            var s=state(h)
            val p=h.price
            val at=h.priceAtMs
            val valid=h.average.isFinite()&&h.average>0&&h.quantity>0
            val expectedDay=EquityEodResearchRepository.latestEligibleDate(z).toString()
            val cached=trends[h.symbol]
            val daily=if(cached!=null&&cached.expectedDay==expectedDay&&now-cached.at in 0L..60_000L)cached else {
                DailyCache(now,expectedDay,P.trend(eod.portfolioDailyBars(h.symbol)),eod.portfolioLastClose(h.symbol)).also{trends[h.symbol]=it}
            }
            val t=daily.trend
            // Existing trading positions are not enrolled. Holdings with unknown free quantity are observed only.
            val eligible=market&&inventoryFresh&&valid&&p!=null&&at!=null&&now-at in 0L..180_000L&&h.symbol !in inv.cncPositionSymbols
            var saved=true
            val previousAt=s?.lastAt?:0L
            if(eligible&&p!=null&&at!=null) {
                val prior=s?:P.initial(h.average,h.quantity).let{base->
                    // Adoption cannot replay previously earned milestones as simulated sales.
                    val next=((kotlin.math.floor(((p/h.average-1)*100)/10).toInt()+1)*10).coerceAtLeast(10)
                    base.copy(nextProfit=next)
                }
                val updated=P.observe(prior,h.quantity,h.average,p,at)
                if(updated!=s) {
                    saved=prefs.edit().putString(key(h),gson.toJson(updated)).commit()
                    if(saved)s=updated
                }
            }
            val c=when {
                !saved -> P.Candidate("BLOCKED","Research state write failed")
                !eligible -> P.Candidate("WAIT","No fresh market/inventory evidence or overlapping CNC position")
                t==null||t.latest!=expectedDay -> P.Candidate("WAIT","Missing current daily history")
                s==null||p==null -> P.Candidate("WAIT","No valid observation")
                else -> P.candidate(s,t,p,minOf(amount,remaining),h.symbol in neg)
            }
            val current=s
            if(eligible&&saved&&current!=null&&p!=null&&at!=null&&at>previousAt){
                val added=P.paperAdd(current,c,p,at,minOf(amount,remaining))
                if(added!=current){
                    if(prefs.edit().putString(key(h),gson.toJson(added)).commit()){
                        remaining=(remaining-(added.addedCost-current.addedCost)).coerceAtLeast(0.0)
                        s=added
                    }else saved=false
                }
            }
            val mark=p?.takeIf{it.isFinite()&&it>0}?:daily.close?.second?:s?.samples?.lastOrNull()?.price
            val source=when{p!=null&&p.isFinite()&&p>0->"Sampled sweep";daily.close!=null->"EOD "+daily.close.first;mark!=null->"Last stored sample";else->"Unavailable"}
            Row(h,s,t,if(!saved)P.Candidate("BLOCKED","Research state write failed") else c,mark,source)
        }
        val result=Snapshot(inv.inventoryAtMs,rows,inv.cncPositionSymbols,amount,remaining)
        // Keep latest research reasons, not a second copy of the complete paper journal.
        val decisions=gson.toJson(rows.map{r->mapOf("symbol" to r.holding.symbol,"price_at_ms" to r.holding.priceAtMs,
            "kind" to r.candidate.kind,"reason" to r.candidate.reason,"paper_qty" to r.candidate.quantity,
            "daily_bar_count" to r.trend?.count,"armed" to r.state?.armed)})
        if(prefs.getString("latest_decisions","")!=decisions) prefs.edit().putString("latest_decisions",decisions).apply()
        return result
    }
}
