package com.multify.traderpro.engine

import java.time.Instant
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.abs

/** Offline sampled research only. No broker, settings or order dependencies. */
internal object IntelligencePreviewPolicy {
    private val zone = ZoneId.of("Asia/Kolkata")
    const val COST_PCT = 0.30
    const val ENTRY_SLIPPAGE_PCT = 0.10
    const val MAX_HOLD_MS = 60L * 60_000
    data class Signal(val id:String,val symbol:String,val at:Long,val targetPct:Double,val range:Boolean)
    data class Sample(val start:Long,val end:Long,val price:Double)
    data class Trade(val signal:Signal,val entryAt:Long,val exitAt:Long?,val entry:Double,val quantity:Int,
        val state:String,val net:Double?,val mfe:Double,val mae:Double)
    data class Portfolio(val initial:Double,val ending:Double,val trades:List<Trade>,
        val skipped:Int,val censored:Int,val drawdown:Double)
    fun date(ms:Long)=Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    private fun close(ms:Long)=date(ms).atTime(15,30).atZone(zone).toInstant().toEpochMilli()

    // Capital-constrained, one position at a time. Unknown exits reserve capital
    // until the end of the study; no optimistic reuse of unobserved cash.
    fun portfolio(signals:List<Signal>,paths:Map<String,List<Sample>>,capital:Double=20000.0,
        useTrail:Boolean=true):Portfolio {
        require(capital.isFinite() && capital>0)
        var cash=capital;var peak=capital;var drawdown=0.0;var availableAt=0L
        var skipped=0;var censored=0
        val trades=mutableListOf<Trade>()
        for(s in signals.distinctBy{it.id}.sortedWith(compareBy<Signal>{it.at}.thenBy{it.id})){
            if(s.at<=0||s.targetPct<=0||!s.targetPct.isFinite()||s.at<=availableAt||cash<=0){
                skipped++;continue
            }
            val sessionClose=close(s.at)
            val seq=paths[s.symbol].orEmpty().filter{
                it.start>s.at && it.end>=it.start && it.end<=sessionClose &&
                    date(it.end)==date(s.at) && it.price.isFinite() && it.price>0
            }.groupBy{it.end}.values.filter{g->g.map{it.price}.distinct().size==1}
                .map{it.first()}.sortedBy{it.end}
            val first=seq.firstOrNull()?.takeIf{it.end-s.at<=180_000}
            if(first==null){skipped++;continue}
            val entry=first.price*(1+ENTRY_SLIPPAGE_PCT/100)
            val quantity=floor(cash/(entry*(1+COST_PCT/100))).toInt()
            if(quantity<=0){skipped++;continue}
            val end=minOf(sessionClose,first.end+MAX_HOLD_MS)
            val post=seq.filter{it.start>first.end && it.end<=end}
            var high=entry;var mfe=0.0;var mae=0.0
            var exit:Sample?=null;var state="CENSORED"
            for(p in post){
                val move=(p.price/entry-1)*100
                mfe=maxOf(mfe,move);mae=minOf(mae,move)
                // Prior observed high-water only; sampled stop crossings fill
                // at the adverse observed price, never ideal trigger price.
                val trail=if(!s.range&&useTrail)SteppedTrailingPolicy.stopGainPctForHighWater(entry,high) else null
                val stop=trail?:if(s.range)-1.0 else -2.0
                if(move<=stop+1e-9){exit=p;state=if(trail!=null)"TRAIL_EXIT" else "STOP_FIRST";break}
                if(move>=s.targetPct){exit=p;state="TARGET_FIRST";break}
                high=maxOf(high,p.price)
            }
            if(exit==null && end==first.end+MAX_HOLD_MS &&
                post.lastOrNull()?.end?.let{it>=end-180_000}==true){
                exit=post.last();state="HORIZON_EXIT"
            }
            val net=exit?.let{quantity*(it.price-entry-entry*COST_PCT/100)}
            if(net==null){censored++;availableAt=Long.MAX_VALUE}
            else {cash+=net;availableAt=exit!!.end;peak=maxOf(peak,cash);drawdown=maxOf(drawdown,(peak-cash)/peak*100)}
            trades+=Trade(s,first.end,exit?.end,entry,quantity,state,net,mfe,mae)
        }
        return Portfolio(capital,cash,trades,skipped,censored,drawdown)
    }
    fun regime(up:Int,down:Int,known:Int):String {
        if(known<100||up<0||down<0||up+down>known)return "UNKNOWN"
        val balance=(up-down).toDouble()/known
        return when {balance>=.35->"BROAD_BULLISH";balance<=-.35->"BROAD_BEARISH";else->"MIXED"}
    }
    // Challenger: retain strongest of correlated Fixed/Range inputs; opposite
    // signs are left as a conflict and removed rather than double counted.
    fun dailyChallenger(day:List<DailyTopFivePolicy.Candidate>,weights:Map<String,Double>,cutoff:Long):List<DailyTopFivePolicy.Pick>{
        val transformed=day.map{c->
            val valid=c.evidence.filter{it.atMs in 1..cutoff && it.value.isFinite() && abs(it.value)<=1}
            val setup=valid.filter{it.family=="fixed"||it.family=="range"}
            val one=if(setup.any{it.value>0}&&setup.any{it.value<0})null else
                setup.maxByOrNull{abs(it.value*(weights[it.family]?:0.0))}
            c.copy(evidence=valid.filterNot{it.family=="fixed"||it.family=="range"}+listOfNotNull(one))
        }
        return DailyTopFivePolicy.rank(transformed,weights,cutoff)
    }
}
