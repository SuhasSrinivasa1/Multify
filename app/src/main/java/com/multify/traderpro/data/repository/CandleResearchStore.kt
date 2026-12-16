package com.multify.traderpro.data.repository

import android.content.Context
import android.util.AtomicFile
import com.google.gson.Gson
import com.multify.traderpro.engine.CandleResearchPolicy as P
import com.multify.traderpro.engine.FixedCandle
import com.multify.traderpro.engine.CandleOneSidePolicy as OneSide
import java.util.Locale
import java.io.File
import java.time.Instant
import kotlin.math.sqrt

/** Bounded independent Candle journal. No Fixed inputs, network ownership or execution authority. */
internal class CandleResearchStore(context:Context){
    data class Row(
        val id:String,val symbol:String,val minutes:Int,val detectedAtMs:Long,
        val match:P.Match,val referenceAtMs:Long=detectedAtMs,val status:String="WATCH_TRIGGER",
        val enteredAtMs:Long?=null,val lastBarAtMs:Long=0L,val exitPrice:Double?=null,
        val netPct:Double?=null,val mfePct:Double?=null,val maePct:Double?=null,
        val timeToEntryMs:Long?=null,val timeToExitMs:Long?=null,
        val barsToEntry:Int?=null,val barsToExit:Int?=null,
        val directionScore:Int?=null,val directionEvidence:String?=null
    )
    data class Stat(
        val pattern:String,val minutes:Int,val events:Int,val target:Int,val stop:Int,
        val unresolved:Int,val meanNetPct:Double?,val independentSessions:Int,
        val wins:Int,val losses:Int,val breakeven:Int,val noEntry:Int,val ambiguous:Int,val censored:Int,val pending:Int,
        val winningReturnSumPct:Double,val losingReturnSumPct:Double,val resolvedWinRatePct:Double?,
        val posteriorWinRatePct:Double?=null,val winRateLower95Pct:Double?=null,
        val winRateUpper95Pct:Double?=null,val distinctSymbols:Int=0,
        val medianMfePct:Double?=null,val medianMaePct:Double?=null,
        val fixedOverlapEvents:Int=0,val fixedDirectionalAgreementEvents:Int=0,
        val evidenceState:String="INSUFFICIENT_SAMPLE"
    )
    data class ContextStat(
        val pattern:String,val minutes:Int,val trendRegime:String,val marketRegime:String,
        val volumeBucket:String,val events:Int,val resolved:Int,val wins:Int,val losses:Int,
        val meanNetPct:Double?,val independentSessions:Int,val posteriorWinRatePct:Double?,
        val winRateLower95Pct:Double?,val winRateUpper95Pct:Double?,
        val evidenceState:String
    )
    data class DirectionTrace(val symbol:String,val asOf:Long,val reason:String,val evidence:String)
    data class Snapshot(
        val rows:List<Row>,val stats:List<Stat>,val evaluatedSymbols:Int,
        val lastEvaluatedAtMs:Long,val catalog:List<P.Spec>,val todayStats:List<Stat>,
        val weekStats:List<Stat>,val overall:Stat,val todayOverall:Stat,val weekOverall:Stat,
        val contextStats:List<ContextStat> = emptyList(),val independentSignalCount:Int=0,
        val fixedOverlapCount:Int=0,val fixedOverlapRatePct:Double?=null,
        val fixedDirectionalAgreementPct:Double?=null,val cachedSymbols:Int=0,val universeSymbols:Int=0,
        val directionTraces:List<DirectionTrace> = emptyList()
    )
    private data class State(val rows:List<Row> = emptyList(),val evaluatedSymbols:Int=0,val lastEvaluatedAtMs:Long=0L,
        val directionTraces:List<DirectionTrace> = emptyList())
    private val file=AtomicFile(File(context.filesDir,"candle_research_v1.json"))
    private val gson=Gson()
    private var state:State?=null
    private val pending=linkedMapOf<String,Row>()
    private fun safeString(value:()->String,default:String):String =
        runCatching{value()}.getOrNull()?.ifBlank{default}?:default
    private fun normalizeRow(row:Row):Row{
        val m=row.match
        val normalized=m.copy(
            trendRegime=safeString({m.trendRegime},"UNKNOWN"),
            companionTrend=safeString({m.companionTrend},"UNKNOWN"),
            multiTimeframeAgreement=safeString({m.multiTimeframeAgreement},"UNKNOWN"),
            volumeBaseline=safeString({m.volumeBaseline},"UNKNOWN"),
            marketRegime=safeString({m.marketRegime},"UNKNOWN"),
            patternFamily=safeString({m.patternFamily},"UNKNOWN"),
            qualityComponents=safeString({m.qualityComponents},"LEGACY_CONTEXT_UNAVAILABLE"),
            discoverySource=safeString({m.discoverySource},"LEGACY_FIXED_COUPLED"),
            logicVersion=safeString({m.logicVersion},"V2_OR_LEGACY")
        )
        return row.copy(match=normalized)
    }
    private fun load():State=state?:runCatching{
        gson.fromJson(file.readFully().toString(Charsets.UTF_8),State::class.java)
    }.getOrNull()?.let{it.copy(rows=it.rows.orEmpty().map(::normalizeRow),directionTraces=it.directionTraces.orEmpty())}?.also{state=it}
        ?:State().also{state=it}
    private fun save(s:State){
        val out=file.startWrite()
        try{out.write(gson.toJson(s).toByteArray(Charsets.UTF_8));file.finishWrite(out);state=s}
        catch(e:Throwable){file.failWrite(out);throw e}
    }
    data class Input(
        val symbol:String,val minutes:Int,val bars:List<FixedCandle>,val asOf:Long,
        val atr:Double?,val ltp:Double?,val marketBreadthPct:Double?=null,
        val companionBars:List<FixedCandle>?=null,val companionMinutes:Int?=null,
        val fixedOverlap:Boolean=false,val source:String="CANDLE_FULL_NSE_LTP_ROTATION"
    )
    data class FollowUp(val day:java.time.LocalDate,val symbol:String,val minutes:Int)
    @Synchronized fun followUps(today:java.time.LocalDate):List<FollowUp> =
        load().rows.asSequence().filter{it.minutes in setOf(5,15)&&it.status in
            setOf("WATCH_TRIGGER","TRIGGERED","CENSORED_MISSING_BARS","CENSORED_GAP","CENSORED_SESSION_END")}
            .map{FollowUp(Instant.ofEpochMilli(it.detectedAtMs).atZone(P.india).toLocalDate(),it.symbol,it.minutes)}
            .filter{it.day>=today.minusDays(7)&&it.day<=today}.distinct()
            .sortedWith(compareBy<FollowUp>{it.day}.thenBy{it.symbol}.thenBy{it.minutes}).toList()

    @Synchronized fun evaluate(inputs:List<Input>,now:Long,detectNew:Boolean=true){
        val prior=load()
        val rows=prior.rows.associateBy{it.id}.toMutableMap()
        val fresh=mutableListOf<Row>()
        val candidates=linkedMapOf<String,MutableList<OneSide.Candidate>>()
        val traces=prior.directionTraces.orEmpty().toMutableList()
        for(input in inputs){
            val symbol=input.symbol.uppercase(Locale.US)
            val minutes=input.minutes
            val asOf=input.asOf
            val step=minutes*60_000L
            val session=P.sessionBars(input.bars,minutes,asOf)
            val day=Instant.ofEpochMilli(asOf).atZone(P.india).toLocalDate()
            for(old in rows.values.filter{it.symbol==symbol&&it.minutes==minutes&&it.status in
                setOf("WATCH_TRIGGER","TRIGGERED","CENSORED_MISSING_BARS","CENSORED_GAP","CENSORED_SESSION_END")}.toList()){
                if(Instant.ofEpochMilli(old.detectedAtMs).atZone(P.india).toLocalDate()!=day)continue
                var r=if(old.status in setOf("CENSORED_MISSING_BARS","CENSORED_GAP","CENSORED_SESSION_END"))
                    old.copy(status=if(old.enteredAtMs==null)"WATCH_TRIGGER" else "TRIGGERED") else old
                val end=r.detectedAtMs+60*60_000L
                val first=((r.detectedAtMs+step-1)/step)*step
                val next=if(r.lastBarAtMs>0)r.lastBarAtMs+step else first
                for(bar in session.filter{it.ts>=next&&it.ts+step<=end}){
                    val expected=if(r.lastBarAtMs>0)r.lastBarAtMs+step else first
                    if(bar.ts!=expected){r=r.copy(status="CENSORED_GAP");break}
                    val m=r.match
                    val trigger=if(m.side==1)bar.high>=m.entry else bar.low<=m.entry
                    val stop=if(m.side==1)bar.low<=m.stop else bar.high>=m.stop
                    val target=if(m.side==1)bar.high>=m.target else bar.low<=m.target
                    r=r.copy(lastBarAtMs=bar.ts)
                    if(r.enteredAtMs==null){
                        if(!trigger){
                            if(stop && m.logicVersion==OneSide.VERSION){r=r.copy(status="INVALIDATED_BEFORE_TRIGGER");break}
                            continue
                        }
                        val gap=m.side*(bar.open-m.entry)>0
                        if(gap||stop||target){r=r.copy(status="AMBIGUOUS_ENTRY");break}
                        r=r.copy(status="TRIGGERED",enteredAtMs=bar.ts,
                            timeToEntryMs=(bar.ts-r.detectedAtMs).coerceAtLeast(0L),
                            barsToEntry=((bar.ts-r.detectedAtMs).coerceAtLeast(0L)/step).toInt(),
                            mfePct=0.0,maePct=0.0)
                        continue
                    }
                    val entry=m.entry
                    // The terminal candle can contain prices AFTER exit. Count only the
                    // known touch and completed non-terminal bars; ambiguity stays unresolved.
                    if(stop&&target){r=r.copy(status="AMBIGUOUS_EXIT");break}
                    if(stop||target){
                        val price=if(stop){if(m.side==1)minOf(m.stop,bar.open)else maxOf(m.stop,bar.open)}else m.target
                        val move=m.side*(price/entry-1)*100
                        r=r.copy(status=if(stop)"STOP_FIRST" else "TARGET_FIRST",exitPrice=price,
                            mfePct=maxOf(r.mfePct?:0.0,move),maePct=minOf(r.maePct?:0.0,move),
                            barsToExit=((bar.ts-(r.enteredAtMs?:bar.ts)).coerceAtLeast(0L)/step).toInt(),
                            timeToExitMs=(bar.ts-(r.enteredAtMs?:bar.ts)).coerceAtLeast(0L),
                            netPct=com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.net(m.side,m.entry,price))
                        break
                    }
                    val favorable=if(m.side==1)(bar.high-entry)/entry*100.0 else (entry-bar.low)/entry*100.0
                    val adverse=if(m.side==1)(bar.low-entry)/entry*100.0 else (entry-bar.high)/entry*100.0
                    r=r.copy(mfePct=maxOf(r.mfePct?:0.0,favorable),maePct=minOf(r.maePct?:0.0,adverse))
                }
                if(r.status in setOf("WATCH_TRIGGER","TRIGGERED")&&asOf>=end)r=expire(r,asOf)
                rows[r.id]=r
            }
            if(!detectNew||now-asOf !in 0..120_000L)continue
            val matches=P.detect(input.bars,minutes,asOf,input.atr,input.ltp,
                input.marketBreadthPct,input.companionBars,input.companionMinutes)
            val list=candidates.getOrPut(symbol){mutableListOf()}
            for(m in matches){
                val enriched=m.copy(discoverySource=input.source,fixedOverlap=input.fixedOverlap,
                    fixedDirectionalAgreement=input.fixedOverlap&&m.side==1)
                list+=OneSide.Candidate(enriched,minutes,asOf)
            }
        }
        // All available timeframes in this evaluation compete before any new row is published.
        // A persisted 60-minute symbol episode prevents flips and repeated alerts even after an early exit.
        for((symbol,options) in candidates){
            val decision=OneSide.select(options)
            val winner=decision.chosen
            val locked=rows.values.any{it.symbol.equals(symbol,true)&&it.match.logicVersion==OneSide.VERSION&&
                OneSide.overlaps(it.detectedAtMs,now)}
            val reason=if(locked)"EXISTING_EPISODE" else decision.reason
            val evidence=decision.scores.joinToString(" | "){s->
                val c=s.candidate
                c.minutes.toString()+"m:"+c.match.pattern+":"+s.support+"/"+s.oppose+":"+s.evidence+
                    ";volume_challenger="+com.multify.traderpro.engine.ConsolidatedResearchPolicy.volumeQuality(c.match.relativeVolume)
            }.take(6000)
            // Deduplicate repeated scans of the same completed interval, including no-pattern observations.
            val anchor=options.maxOfOrNull{it.match.barAtMs}?:inputs.filter{it.symbol.equals(symbol,true)&&it.minutes>0}
                .maxOfOrNull{val step=it.minutes*60_000L;(it.asOf/step-1)*step}?:now
            val trace=DirectionTrace(symbol,anchor,reason,evidence)
            if(traces.none{it.symbol==trace.symbol&&it.asOf==trace.asOf&&it.reason==trace.reason&&it.evidence==trace.evidence})traces+=trace
            if(locked||winner==null)continue
            val c=winner.candidate
            val enriched=c.match.copy(logicVersion=OneSide.VERSION)
            val id=symbol+"|"+c.minutes+"|"+enriched.barAtMs+"|"+enriched.pattern
            if(id in rows)continue
            val row=Row(id,symbol,c.minutes,now,enriched,referenceAtMs=c.asOf,
                directionScore=winner.margin,directionEvidence=winner.evidence)
            rows[id]=row;fresh+=row
        }
        val kept=rows.values.map{expire(it,now)}.sortedByDescending{it.detectedAtMs}.take(5000)
        val retained=traces.takeLast(250)
        val next=if(inputs.isEmpty())prior.copy(rows=kept) else State(kept,inputs.map{it.symbol}.distinct().size,now,retained)
        if(next.rows!=prior.rows||next.directionTraces!=prior.directionTraces)save(next)else state=next
        fresh.forEach{pending[it.id]=it}
        while(pending.size>200)pending.remove(pending.keys.first())
    }
    private fun expire(row:Row,now:Long):Row{
        if(row.status !in setOf("WATCH_TRIGGER","TRIGGERED"))return row
        val status=com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.expiry(
            row.detectedAtMs,row.minutes,row.lastBarAtMs,row.enteredAtMs!=null,now)?:return row
        return row.copy(status=status)
    }
    private fun median(values:List<Double>):Double?{
        if(values.isEmpty())return null
        val s=values.filter{it.isFinite()}.sorted()
        if(s.isEmpty())return null
        return if(s.size%2==1)s[s.size/2] else (s[s.size/2-1]+s[s.size/2])/2.0
    }
    private fun wilson(wins:Int,n:Int):Pair<Double?,Double?>{
        if(n<=0)return null to null
        val z=1.96;val p=wins.toDouble()/n;val z2=z*z
        val denominator=1.0+z2/n
        val center=(p+z2/(2.0*n))/denominator
        val half=z*sqrt((p*(1.0-p)/n)+(z2/(4.0*n*n)))/denominator
        return ((center-half).coerceIn(0.0,1.0)*100.0) to ((center+half).coerceIn(0.0,1.0)*100.0)
    }
    private fun volumeBucket(row:Row)=when{
        row.match.relativeVolume==null->"UNKNOWN"
        row.match.relativeVolume>=1.5->"HIGH"
        row.match.relativeVolume>=1.0->"NORMAL"
        else->"LOW"
    }
    @Synchronized fun restore(json:String):Int{
        val parsed=runCatching{gson.fromJson(json,Snapshot::class.java)}.getOrNull()?:return 0
        val prior=load()
        val rows=prior.rows.associateBy{it.id}.toMutableMap()
        var added=0
        for(raw in parsed.rows.orEmpty().take(5000)){
            val r=normalizeRow(raw)
            val valid=runCatching{
                r.symbol.matches(Regex("[A-Z0-9&.\\-]{1,30}"))&&r.minutes in setOf(1,3,5,15)&&
                    r.detectedAtMs>0&&r.referenceAtMs>0&&r.referenceAtMs<=r.detectedAtMs&&
                    r.id==r.symbol+"|"+r.minutes+"|"+r.match.barAtMs+"|"+r.match.pattern&&
                    r.match.side in setOf(-1,1)&&listOf(r.match.entry,r.match.target,r.match.stop).all{it.isFinite()&&it>0}&&
                    (if(r.match.side==1)r.match.stop<r.match.entry&&r.match.entry<r.match.target else r.match.target<r.match.entry&&r.match.entry<r.match.stop)&&
                    (r.netPct==null||r.netPct.isFinite())&&(r.mfePct==null||r.mfePct.isFinite())&&
                    (r.maePct==null||r.maePct.isFinite())&&
                    (r.status in setOf("TARGET_FIRST","STOP_FIRST"))==(r.netPct!=null)&&
                    (r.netPct==null||r.exitPrice?.let{price->
                        com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.net(r.match.side,r.match.entry,price)?.let{net->kotlin.math.abs(net-r.netPct)<1e-6}
                    }==true)
            }.getOrDefault(false)
            val conflicts=r.match.logicVersion==OneSide.VERSION&&rows.values.any{
                it.match.logicVersion==OneSide.VERSION&&it.symbol.equals(r.symbol,true)&&OneSide.overlaps(it.detectedAtMs,r.detectedAtMs)}
            if(valid&&!conflicts&&r.id !in rows){rows[r.id]=r;added++}
        }
        val traces=(prior.directionTraces.orEmpty()+parsed.directionTraces.orEmpty().takeLast(250).filter{
            runCatching{it.symbol.matches(Regex("[A-Z0-9&._-]{1,32}"))&&it.asOf>0&&it.evidence.length<=6000&&it.reason.length<=80}.getOrDefault(false)
        }).distinct().takeLast(250)
        if(added>0||traces!=prior.directionTraces)save(prior.copy(rows=rows.values.sortedByDescending{it.detectedAtMs}.take(5000),directionTraces=traces))
        return added
    }
    @Synchronized fun drainAlerts(now:Long):List<Row>{
        val current=load().rows.associateBy{it.id}
        val result=pending.values.mapNotNull{current[it.id]}.filter{it.match.logicVersion==OneSide.VERSION&&
            it.status=="WATCH_TRIGGER"&&now-it.detectedAtMs in 0..120_000L}.distinctBy{it.symbol}
        pending.clear()
        return result
    }
    @Synchronized fun snapshot():Snapshot{
        evaluate(emptyList(),System.currentTimeMillis())
        val s=load()
        fun day(row:Row)=Instant.ofEpochMilli(row.detectedAtMs).atZone(P.india).toLocalDate()
        fun evidence(resolved:Int,sessions:Int)=if(resolved>=30&&sessions>=10)
            "ELIGIBLE_FOR_WALK_FORWARD_REVIEW" else "INSUFFICIENT_SAMPLE"
        fun stat(pattern:String,minutes:Int,v:List<Row>):Stat{
            val closedRows=v.filter{it.status in setOf("TARGET_FIRST","STOP_FIRST")&&it.netPct!=null}
            val closed=closedRows.mapNotNull{it.netPct}
            val wins=closed.count{it>0};val losses=closed.count{it<0}
            val lohi=wilson(wins,closed.size)
            val sessions=closedRows.map{day(it)}.distinct().size
            return Stat(pattern,minutes,v.size,v.count{it.status=="TARGET_FIRST"},v.count{it.status=="STOP_FIRST"},
                v.size-closed.size,closed.takeIf{it.isNotEmpty()}?.average(),sessions,
                wins,losses,closed.count{it==0.0},v.count{it.status in setOf("NO_ENTRY_OBSERVED","INVALIDATED_BEFORE_TRIGGER")},
                v.count{it.status.startsWith("AMBIGUOUS")},v.count{it.status.startsWith("CENSORED")},
                v.count{it.status in setOf("WATCH_TRIGGER","TRIGGERED")},closed.filter{it>0}.sum(),
                closed.filter{it<0}.sum(),if(closed.isEmpty())null else wins*100.0/closed.size,
                (wins+1.0)/(closed.size+2.0)*100.0,lohi.first,lohi.second,
                v.map{it.symbol}.distinct().size,median(closedRows.mapNotNull{it.mfePct}),
                median(closedRows.mapNotNull{it.maePct}),v.count{it.match.fixedOverlap},
                v.count{it.match.fixedDirectionalAgreement},evidence(closed.size,sessions))
        }
        fun stats(rows:List<Row>)=rows.groupBy{it.match.pattern to it.minutes}
            .map{(key,v)->stat(key.first,key.second,v)}.sortedByDescending{it.events}
        val today=java.time.LocalDate.now(P.india)
        val weekStart=today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val currentRows=s.rows.filter{it.match.logicVersion==OneSide.VERSION}
        val todayRows=currentRows.filter{day(it)==today};val weekRows=currentRows.filter{day(it) in weekStart..today}
        val contextStats=currentRows.groupBy{listOf(it.match.pattern,it.minutes.toString(),it.match.trendRegime,
            it.match.marketRegime,volumeBucket(it)).joinToString("|")}.map{(key,v)->
            val parts=key.split("|")
            val resolved=v.filter{it.status in setOf("TARGET_FIRST","STOP_FIRST")}.mapNotNull{it.netPct}
            val wins=resolved.count{it>0};val sessions=v.filter{it.status in setOf("TARGET_FIRST","STOP_FIRST")}.map{day(it)}.distinct().size
            val lohi=wilson(wins,resolved.size)
            ContextStat(parts[0],parts[1].toIntOrNull()?:0,parts[2],parts[3],parts[4],
                v.size,resolved.size,wins,resolved.count{it<0},resolved.takeIf{it.isNotEmpty()}?.average(),
                sessions,(wins+1.0)/(resolved.size+2.0)*100.0,lohi.first,lohi.second,
                evidence(resolved.size,sessions))
        }.sortedWith(compareByDescending<ContextStat>{it.resolved}.thenByDescending{it.events}).take(80)
        val independent=currentRows.filter{it.match.discoverySource=="CANDLE_FULL_NSE_LTP_ROTATION"}
        val overlap=independent.count{it.match.fixedOverlap}
        val agree=independent.count{it.match.fixedDirectionalAgreement}
        return Snapshot(s.rows,stats(currentRows),s.evaluatedSymbols,s.lastEvaluatedAtMs,P.catalog,
            stats(todayRows),stats(weekRows),stat("All",0,currentRows),stat("Today",0,todayRows),
            stat("Week",0,weekRows),contextStats,independent.size,overlap,
            independent.takeIf{it.isNotEmpty()}?.let{overlap*100.0/it.size},
            independent.filter{it.match.fixedOverlap}.takeIf{it.isNotEmpty()}?.let{agree*100.0/it.size},
            directionTraces=s.directionTraces.orEmpty())
    }
}
