package com.multify.traderpro.data.repository

import android.content.Context
import android.util.AtomicFile
import com.google.gson.Gson
import com.multify.traderpro.data.logging.AuditLogger
import com.multify.traderpro.engine.DailyTopFivePolicy as P
import com.multify.traderpro.engine.InstitutionalHistoryPolicy
import com.multify.traderpro.engine.NseEquitySessionCalendar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only research sources. No order client, no new broker calls, no trading settings. */
@Singleton
class DailyTopFiveRepository @Inject constructor(
    @ApplicationContext context:Context,
    private val eod:EquityEodResearchRepository,
    private val fixed:FixedRecommendationStore,
    private val sweeps:FixedMarketDiscoveryStateStore,
    private val news:ForecastNewsJournal,
    private val liveNews:LiveNewsIntelligence,
    private val trading:TradingRepository,
    private val audit:AuditLogger
) {
    data class Capture(val session:String,val atMs:Long,val eodDay:String,
        val candidates:List<P.Candidate>,val sources:Map<String,String>,val references:Map<String,Double>)
    data class Day(val date:String,val cutoffMs:Long,val lockedAtMs:Long,val sourceSession:String,
        val status:String,val model:String,val learning:P.Learning,
        val candidates:List<P.Candidate>,val picks:List<P.Pick>,val sources:Map<String,String>)
    data class View(val date:String,val day:Day?,val outcomes:Map<String,P.Result>,val message:String)
    private data class Outcomes(val rows:Map<String,P.Result> = emptyMap(),val examples:List<P.Example> = emptyList())
    private val dir=File(context.filesDir,"daily_top_five_v1").apply{mkdirs()}
    private val prefs=context.getSharedPreferences("daily_top_five_v1",Context.MODE_PRIVATE)
    private val gson=Gson()
    private val mutex=Mutex()
    private var lastCapture=0L
    private var lastEvaluate=0L
    private val fileLock=DailyTopFivePortableBackup.lock
    private fun now()=ZonedDateTime.now(P.india)
    private fun file(name:String)=File(dir,name)
    private fun <T> read(name:String,clazz:Class<T>):T?=synchronized(fileLock){
        runCatching { gson.fromJson(AtomicFile(file(name)).readFully().toString(Charsets.UTF_8),clazz) }.getOrNull()
    }
    private fun write(name:String,value:Any)=synchronized(fileLock){
        val atom=AtomicFile(file(name))
        val out=atom.startWrite()
        try{out.write(gson.toJson(value).toByteArray(Charsets.UTF_8));atom.finishWrite(out)}
        catch(e:Throwable){atom.failWrite(out);throw e}
    }
    private fun dayName(d:String)="day-"+d+".json"
    private fun outcomeName(d:String)="outcomes-"+d+".json"
    private fun capturedSession(now:ZonedDateTime):String? {
        val first=prefs.getString("first_local_day","")?:return null
        for(i in 0L..10L){
            val day=now.toLocalDate().minusDays(i).toString()
            if(day<first)continue
            val h=sweeps.loadHealth(day)?:continue
            val s=sweeps.load(day)?:continue
            if(h.abortedForNetwork||h.batchErrors!=0||h.coverageRatio<.85||s.previousLtps.isEmpty())continue
            val at=Instant.ofEpochMilli(s.updatedAtMs).atZone(P.india)
            if(at.toLocalDate().toString()!=day || !NseEquitySessionCalendar.isOpen(at) ||
                s.updatedAtMs<prefs.getLong("first_local_ms",Long.MAX_VALUE))continue
            return day
        }
        // Discovery store can retain only its most recent day; preserve prior observed marker.
        return prefs.getString("last_observed_session",null)
    }
    /** UI only reads frozen local records, never triggers a ranking. */
    fun view():View {
        val at=now();val today=at.toLocalDate().toString()
        // Keep the previous locked list until the next regular morning window.
        val date=if(at.toLocalTime()<LocalTime.of(9,0)||!P.regularSessionDate(at.toLocalDate())){
            synchronized(fileLock){dir.listFiles().orEmpty().filter{it.name.startsWith("day-")&&it.name.endsWith(".json")}
                .map{it.name.removePrefix("day-").removeSuffix(".json")}.filter{it<today}.maxOrNull()}?:today
        }else today
        val day=read(dayName(date),Day::class.java)
        return View(date,day,read(outcomeName(date),Outcomes::class.java)?.rows.orEmpty(),
            when {
                day!=null && date!=today->"Previous locked session · next list at 09:00–09:15 IST"
                day!=null->day.status
                at.toLocalTime()>=LocalTime.of(9,15)->"No locked picks today. Learning / morning window missed."
                else->"Waiting for 09:00–09:15 IST; first observed session is learning only."
            })
    }
    // Called by OS fallback only; the existing service collector remains primary.
    // Shared LiveNewsIntelligence mutex prevents parallel exchange polling.
    suspend fun backgroundCycle() {
        val at=now()
        if(!P.morning(at) && !NseEquitySessionCalendar.isOpen(at)){
            try { liveNews.cycle() } catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){audit.logAsync("DAILY_TOP_FIVE","NEWS_FALLBACK_FAILED",mapOf("type" to e.javaClass.simpleName))}
        }
        cycle()
    }
    suspend fun cycle()=mutex.withLock {
        val at=now();val date=at.toLocalDate().toString()
        if(!prefs.contains("first_local_day"))prefs.edit().putString("first_local_day",date)
            .putLong("first_local_ms",System.currentTimeMillis()).commit()
        val observed=capturedSession(at)
        if(observed!=null)prefs.edit().putString("last_observed_session",observed).apply()
        // Morning lock uses only a physically saved pre-09:00 snapshot. Never read new
        // signal inputs after cutoff; Android scheduling delays cannot create hindsight.
        if(P.morning(at)&&read(dayName(date),Day::class.java)==null && !file(dayName(date)).exists()){
            val cap=read("capture.json",Capture::class.java)
            val cutoff=P.cutoff(at.toLocalDate())
            if(cap!=null && cap.session==P.previousRegularSessionDate(at.toLocalDate()).toString() && cap.atMs<=cutoff &&
                cutoff-cap.atMs<=30*60_000L && cap.eodDay==cap.session){
                val learned=learning(date,cutoff)
                val candidates=withCutoffNews(cap,cutoff)
                val picks=P.rank(candidates,learned.weights,cutoff)
                val day=Day(date,cutoff,System.currentTimeMillis(),cap.session,
                    if(picks.isEmpty())"NO QUALIFIED PICKS" else "LOCKED · RESEARCH ONLY",
                    P.VERSION,learned,candidates,picks,cap.sources+mapOf("news_cutoff" to "09:00 IST; timestamped journal records only"))
                if(P.morning(now())){
                    write(dayName(date),day)
                    audit.logAsync("DAILY_TOP_FIVE","LOCKED",mapOf("date" to date,"picks" to picks.size,
                        "source_session" to cap.session,"no_orders" to true,"groww_requests" to 0))
                }
            }
            return@withLock
        }
        val ms=System.currentTimeMillis()
        val preCutoff=at.toLocalTime()<LocalTime.of(9,0)
        val off=EquityEodResearchRepository.afterHours(at)||preCutoff
        // Local snapshots only, bounded cadence; do not run expensive EOD queries in active scanning.
        if(off && observed!=null && (ms-lastCapture>=15*60_000L ||
            (preCutoff && at.toLocalTime()>=LocalTime.of(8,45) && ms-lastCapture>=3*60_000L))){
            lastCapture=ms
            val snapshot=eod.snapshot()
            evaluate(snapshot)
            if(snapshot.latestDay==observed){
                val cap=collect(observed,snapshot)
                val end=now()
                // Never overwrite the last pre-cutoff capture during the lock window.
                if(end.toLocalTime()<LocalTime.of(9,0)||end.toLocalTime()>=LocalTime.of(15,30))
                    write("capture.json",cap)
            }
        } else if(off && ms-lastEvaluate>=30*60_000L){
            evaluate(eod.snapshot())
        }
    }
    private fun collect(session:String,s:EquityResearchSnapshot):Capture {
        val time=System.currentTimeMillis()
        val start=LocalDate.parse(session).atTime(9,15).atZone(P.india).toInstant().toEpochMilli()
        val values=linkedMapOf<String,MutableMap<String,P.Evidence>>()
        fun add(sym:String,f:String,v:Double,detail:String,stamp:Long=time){
            if(sym.isBlank()||sym.startsWith("BSE:")||!v.isFinite()||stamp !in 1..time)return
            val p=values.getOrPut(sym){linkedMapOf()}
            val old=p[f]
            if(old==null||abs(v)>abs(old.value))p[f]=P.Evidence(f,v.coerceIn(-1.0,1.0),detail,stamp)
        }
        for(r in fixed.archivedRecommendations().filter{it.recommendationDate==session && it.generatedAtMs in start..time}){
            // Yesterday's publication is positive setup evidence, not tomorrow's realized return.
            if(r.executionEligible)add(r.symbol,"fixed",.8,"Prior-session Fixed recommendation")
        }
        for(r in trading.dailyTopFiveRangeEvidence().filter{it.confirmedAtMs in start..time &&
            Instant.ofEpochMilli(it.confirmedAtMs).atZone(P.india).toLocalDate().toString()==session}){
            add(r.symbol,"range",.8,"Prior-session Working Range confirmation",r.confirmedAtMs)
        }
        for(r in fixed.archivedObservations().filter{it.recommendationDate==session && it.scanAtMs in start..time && it.executionEligible}){
            if(r.qualityTier=="PRIMARY")add(r.symbol,"fixed",.45,"Prior-session PRIMARY observation",r.scanAtMs)
            else if(r.qualityTier=="SECONDARY")add(r.symbol,"fixed",.2,"Prior-session SECONDARY observation",r.scanAtMs)
        }
        for(r in s.largeCaps){
            val strength=when {
                r.swingResearch && r.fiveDayPct>0 && r.ema20>r.ema50 -> .85
                r.swingResearch -> .55
                r.fiveDayPct<0 && r.twentyDayPct<0 && r.ema20<r.ema50 -> -.8
                else -> (r.relativeFiveDayPct?:0.0).div(5).coerceIn(-.5,.5)
            }
            add(r.symbol,"equity",strength,"Equity watch: 5d "+r.fiveDayPct+"%, 20d "+r.twentyDayPct+"%")
        }
        for(r in s.sectionResults){
            val w=r.watch
            if(w.anchorDay==session && w.capturedAt in start..time && w.section.startsWith("Equity intraday"))
                add(w.symbol,"equity",.55,"Captured prior-session Equity intraday research",w.capturedAt)
        }
        for(r in s.threeMonthLowRows+s.sixMonthLowRows)if(r.latestDate.toString()==session)
            add(r.symbol,"support",-.15,"Near "+r.lookbackMonths+"M low; not a rebound by itself")
        for((symbol,e) in s.largeWatchEvidence)if(e.eodDate==session && e.marketDate==session && e.indexEvidenceComplete){
            val relative=e.features["stock_vs_sector_5d_pct"]
            val sector=e.features["sector_eod_move_pct"]
            val nifty=e.features["nifty_eod_move_pct"]
            if(relative!=null&&sector!=null&&nifty!=null)
                add(symbol,"context",(relative/5*.5+sector/2*.3+nifty/2*.2).coerceIn(-1.0,1.0),
                    "Relative 5d vs sector "+relative+"%; sector "+sector+"%; Nifty "+nifty+"%")
        }
        for(r in s.historicalLow3+s.historicalLow6)if(r.day==session)
            add(r.symbol,"support",if(r.distancePct<0)-.65 else -.15,"Historical "+r.months+"M low distance "+r.distancePct+"%")
        for(r in s.singleRebound3+s.singleRebound6+s.adaptiveLowThreeRows+s.adaptiveLowSixRows)
            if(r.asOfDay==session)add(r.symbol,"support",if(r.reactions.size>=2).85 else .55,
                "Support retest "+r.months+"M; "+r.reactions.size+" historical reactions")
        // Deduplicated exchange disclosures; named subset, not total FII/DII activity.
        val inst=s.institutional
        val verified=inst.copy(history=inst.history.filter{it.receivedAtMs in 1..time},
            bulk=inst.bulk?.takeIf{it.receivedAtMs in 1..time},block=inst.block?.takeIf{it.receivedAtMs in 1..time},
            promoter=inst.promoter?.takeIf{it.receivedAtMs in 1..time},sessions=inst.sessions.filter{it<=session})
        for(side in listOf("BUY","SELL")){
            val window=InstitutionalHistoryPolicy.window(verified,"COMBINED",side,"ALL",5,null,20)
            for(r in window.rows)if(abs(r.net)>0)
                add(r.symbol,"institutional",if(side=="BUY").7 else -.7,
                    "Disclosed net "+r.net+" INR; matched FII side "+r.fiiSide+", DII side "+r.diiSide)
        }
        // News is merged at lock from the as-of journal, not from a stale EOD capture.
        val rows=values.mapNotNull{(symbol,ev)->
            val ref=s.entryEodCloses[symbol]?.takeIf{it.isFinite()&&it>0}?:return@mapNotNull null
            P.Candidate(symbol,ref,ev.values.toList())
        }
        return Capture(session,System.currentTimeMillis(),s.latestDay,rows,
            mapOf("fixed" to "Stored prior-session signals","range" to "Stored confirmed Range signals",
                "equity" to "NSE EOD equity watch "+s.latestDay,"support" to "3M/6M local evidence",
                "institutional" to "Disclosed deals, coverage incomplete","news" to liveNews.snapshot().sourceStatus,
                "market_context" to s.niftyEodRegime),
            s.entryEodCloses.filterValues{it.isFinite()&&it>0.0})
    }
    private fun withCutoffNews(cap:Capture,cutoff:Long):List<P.Candidate>{
        val start=LocalDate.parse(cap.session).atTime(9,15).atZone(P.india).toInstant().toEpochMilli()
        val rows=cap.candidates.associateBy{it.symbol}.toMutableMap()
        val known=news.dailyTopFiveAsOf(start,cutoff).filter{it.symbol.isNotBlank()&&!it.symbol.startsWith("BSE:")}
            .distinctBy{it.symbol+"|"+it.headline.trim().lowercase()}
        for((symbol,events) in known.groupBy{it.symbol}){
            val reference=cap.references[symbol]?.takeIf{it.isFinite()&&it>0.0}?:continue
            val signed=events.mapNotNull{r->when(r.liveNews?.sentiment){
                "POSITIVE"->1.0;"NEGATIVE"->-1.0;else->null}}
            if(signed.isEmpty())continue
            val stamp=events.maxOf{it.dailyTopFiveKnownAtMs?:0L}
            val ev=P.Evidence("news",signed.average(),
                signed.size.toString()+" distinct directional disclosures; latest: "+
                    events.maxByOrNull{it.publishedAtMs}?.headline.orEmpty().take(160),stamp)
            val base=rows[symbol]?.evidence.orEmpty().filter{it.family!="news"}
            rows[symbol]=P.Candidate(symbol,reference,base+ev)
        }
        return rows.values.toList()
    }
    private fun evaluate(s:EquityResearchSnapshot){
        lastEvaluate=System.currentTimeMillis()
        val at=now();val today=at.toLocalDate().toString()
        for((date,bars) in s.sessionBars){
            if(date>today || (date==today && at.toLocalTime()<LocalTime.of(15,30)))continue
            val day=read(dayName(date),Day::class.java)?:continue
            val old=read(outcomeName(date),Outcomes::class.java)?:Outcomes()
            val results=old.rows.toMutableMap()
            for(p in day.picks)if(p.symbol !in results)
                bars[p.symbol]?.let{P.outcome(p,it,System.currentTimeMillis())}?.let{results[p.symbol]=it}
            val examples=old.examples.toMutableList()
            val known=examples.map{it.symbol to it.family}.toMutableSet()
            for(c in day.candidates){
                val b=bars[c.symbol]?:continue
                val o=b.open?:continue;val close=b.close?:continue
                if(!o.isFinite()||!close.isFinite()||o<=0||close<=0)continue
                for(ev in c.evidence)if(known.add(c.symbol to ev.family))
                    examples+=P.Example(date,c.symbol,ev.family,ev.value,(close/o-1)*100)
            }
            if(results!=old.rows||examples!=old.examples)write(outcomeName(date),Outcomes(results,examples))
        }
    }
    private fun learning(date:String,cutoff:Long):P.Learning {
        val rows=dir.listFiles().orEmpty().filter{it.name.startsWith("outcomes-")&&it.name.endsWith(".json")&&
            it.name.removePrefix("outcomes-").removeSuffix(".json")<date && it.lastModified()<=cutoff}
            .sortedByDescending{it.name}.take(90).flatMap{read(it.name,Outcomes::class.java)?.examples.orEmpty()}
        return P.learn(rows)
    }
}
