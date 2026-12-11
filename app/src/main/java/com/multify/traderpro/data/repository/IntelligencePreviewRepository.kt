package com.multify.traderpro.data.repository

import android.content.Context
import com.multify.traderpro.data.logging.FixedMarketPathCodec
import com.multify.traderpro.engine.IntelligencePreviewPolicy as P
import com.multify.traderpro.engine.NseEquitySessionCalendar
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Operator-triggered, bounded after-hours report. Reuses saved data only. */
@Singleton
class IntelligencePreviewRepository @Inject constructor(
    @ApplicationContext private val context:Context,
    private val fixed:FixedRecommendationStore,
    private val trading:TradingRepository,
    private val daily:DailyTopFiveRepository
){
    internal data class Report(val lines:List<String>,val elapsedMs:Long)
    internal fun report():Report {
        val began=android.os.SystemClock.elapsedRealtime()
        val now=ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
        fun result(lines:List<String>)=Report(lines,android.os.SystemClock.elapsedRealtime()-began)
        if(NseEquitySessionCalendar.isOpen(now) || NseEquitySessionCalendar.isPreOpenAuctionWindow(now))
            return result(listOf("Research report deferred during trading/pre-open. No extra requests."))
        val archived=fixed.archivedRecommendations()
        val ranges=trading.dailyTopFiveRangeEvidence()
        val dates=(archived.map{it.recommendationDate}+ranges.filter{it.confirmedAtMs>0}.map{P.date(it.confirmedAtMs).toString()})
            .filter{it<=now.toLocalDate().toString()}.distinct().sortedDescending()
        val date=dates.firstOrNull()
        val lines=mutableListOf("Research preview · no orders or network requests",
            "Streaming: existing opt-in backend probe remains disabled; no Android feed validated.",
            "Historical cache: production semantics unchanged; request saving not yet measured.")
        val day=daily.view().day
        if(day!=null){
            val alternate=P.dailyChallenger(day.candidates,day.learning.weights,day.cutoffMs)
            lines+="Daily Top 5 challenger (same locked input, not a new recommendation): "+alternate.joinToString{it.symbol+if(it.side==1)" LONG" else " BEARISH"}
            lines+="Original list remains locked. Overlap: "+alternate.count{a->day.picks.any{it.symbol==a.symbol&&it.side==a.side}}+"/"+day.picks.size
        }
        if(date==null)return result(lines+ "No saved Fixed/Range session yet. Collect data first.")
        val fixedRows=archived.filter{it.recommendationDate==date&&it.executionEligible}
        val rangeRows=ranges.filter{it.confirmedAtMs>0&&P.date(it.confirmedAtMs).toString()==date}
        val symbols=(fixedRows.map{it.symbol}+rangeRows.map{it.symbol}).toSet()
        val notices=mutableMapOf<Pair<String,Long>,Long>()
        // Audit is bounded; a missing publication is excluded, not guessed.
        val audit=File(context.filesDir,"audit")
        var readBytes=0L
        for(f in audit.listFiles().orEmpty().filter{it.isFile&&it.name.endsWith(".jsonl")}.sortedByDescending{it.lastModified()}.take(5)){
            if(f.length()>32L*1024*1024||readBytes+f.length()>64L*1024*1024)continue
            readBytes+=f.length()
            f.forEachLine{line->
                if(line.length>100_000||!line.contains("FIXED_NOTIFICATION_POSTED"))return@forEachLine
                val j=runCatching{JSONObject(line)}.getOrNull()?:return@forEachLine
                if(j.optString("event")!="FIXED_NOTIFICATION_POSTED"&&j.optString("original_event")!="FIXED_NOTIFICATION_POSTED")return@forEachLine
                val d=j.optJSONObject("details")?:return@forEachLine
                val sym=d.optString("symbol");val start=d.optLong("recommendation_generated_at_ms");val at=d.optLong("notification_posted_at_ms")
                if(sym in symbols&&start>0&&at>=start&&P.date(at).toString()==date)
                    notices.merge(sym to start,at){a,b->minOf(a,b)}
            }
        }
        val signals=fixedRows.mapNotNull{r->notices[r.symbol to r.generatedAtMs]?.let{P.Signal("F:"+r.id,r.symbol,it,r.targetPct,false)}}+
            rangeRows.map{P.Signal("R:"+it.symbol+":"+it.confirmedAtMs,it.symbol,it.confirmedAtMs,it.targetPct,true)}
        val paths=mutableMapOf<String,MutableList<P.Sample>>()
        val seen=mutableSetOf<Pair<Long,Long>>()
        var lastBreadth="UNKNOWN";var lastAt=0L
        val dir=File(context.filesDir,"fixed_market_path_telemetry")
        for(f in dir.listFiles().orEmpty().filter{it.isFile&&it.name.matches(Regex("fixed_market_path(\\.[1-3])?\\.jsonl"))}.sortedByDescending{it.lastModified()}.take(4)){
            if(f.length()>22L*1024*1024)continue
            f.forEachLine{line->
                if(line.length>300_000)return@forEachLine
                val j=runCatching{JSONObject(line)}.getOrNull()?:return@forEachLine
                if(j.optString("date_ist")!=date||j.optString("phase")!="OFFICIAL_FIXED_MARKET_WIDE_DISCOVERY")return@forEachLine
                val n=j.optInt("universe_count");val valid=j.optInt("valid_price_count")
                val start=j.optLong("scan_started_at_ms");val end=j.optLong("sweep_completed_at_ms")
                if(n<=0||valid.toDouble()/n<.85||start<=0||end<start||!seen.add(start to end))return@forEachLine
                val prices=FixedMarketPathCodec.unpack(j.optString("full_market_ltp_packed"))
                for(sym in symbols)prices[sym]?.let{paths.getOrPut(sym){mutableListOf()}.add(P.Sample(start,end,it))}
                val b=j.optJSONObject("relative_to_first_sweep_counts")
                if(end>lastAt&&b!=null){lastAt=end;lastBreadth=P.regime(b.optInt("up"),b.optInt("down"),b.optInt("known"))}
            }
        }
        val baseline=P.portfolio(signals,paths)
        val alternate=P.portfolio(signals,paths,useTrail=false)
        fun money(n:Double)=String.format(java.util.Locale.US,"%.2f",n)
        lines+="Session "+date+" · "+seen.size+" eligible sampled sweeps · "+signals.size+" signals; "+(fixedRows.size-signals.count{!it.range})+" Fixed missing publication"
        lines+="Market breadth heuristic: "+lastBreadth+" (relative to first observed sweep, not exchange open)"
        lines+="Virtual portfolio ₹20,000 · one position · observed entry plus 0.10% · 0.30% assumed round-trip cost · 60m"
        lines+="Closed trades "+baseline.trades.count{it.net!=null}+" · skipped "+baseline.skipped+" · censored "+baseline.censored
        lines+="Closed-trade cash change ₹"+money(baseline.ending-baseline.initial)+" · closed-equity drawdown "+money(baseline.drawdown)+"%"
        lines+="No-trail shadow comparison: ₹"+money(alternate.ending-alternate.initial)+" closed-trade change; "+alternate.censored+" censored. Not comparable when exposure/maturity differs."
        lines+="Stock DNA (one session only; not calibrated):"
        for((symbol,ts) in baseline.trades.groupBy{it.signal.symbol}.entries.take(15)){
            lines+=symbol+" · "+ts.size+" sampled trades · max favourable "+money(ts.maxOf{it.mfe})+"% · max adverse "+money(ts.minOf{it.mae})+"%"
        }
        lines+="Risk: one virtual position only; unresolved exposure is not marked as profit or freed. No actual portfolio/sector risk verified."
        lines+="Sparse samples do not establish intrabar ordering or broker fills. Closed equity excludes unresolved positions. No champion promotion."
        return result(lines)
    }
}
