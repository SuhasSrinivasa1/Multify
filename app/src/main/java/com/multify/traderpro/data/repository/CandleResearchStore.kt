package com.multify.traderpro.data.repository

import android.content.Context
import android.util.AtomicFile
import com.google.gson.Gson
import com.multify.traderpro.engine.CandleResearchPolicy as P
import com.multify.traderpro.engine.FixedCandle
import java.io.File
import java.time.Instant

/** Bounded local journal. No network, no execution, no adaptive modification of rules. */
internal class CandleResearchStore(context:Context){
    data class Row(val id:String,val symbol:String,val minutes:Int,val detectedAtMs:Long,
        val match:P.Match,val referenceAtMs:Long=detectedAtMs,val status:String="WATCH_TRIGGER",val enteredAtMs:Long?=null,
        val lastBarAtMs:Long=0L,val exitPrice:Double?=null,val netPct:Double?=null)
    data class Stat(val pattern:String,val minutes:Int,val events:Int,val target:Int,val stop:Int,
        val unresolved:Int,val meanNetPct:Double?,val independentSessions:Int,
        val wins:Int,val losses:Int,val breakeven:Int,val noEntry:Int,val ambiguous:Int,val censored:Int,val pending:Int,
        val winningReturnSumPct:Double,val losingReturnSumPct:Double,val resolvedWinRatePct:Double?)
    data class Snapshot(val rows:List<Row>,val stats:List<Stat>,val evaluatedSymbols:Int,
        val lastEvaluatedAtMs:Long,val catalog:List<P.Spec>,val todayStats:List<Stat>,val weekStats:List<Stat>,val overall:Stat,val todayOverall:Stat,val weekOverall:Stat)
    private data class State(val rows:List<Row> = emptyList(),val evaluatedSymbols:Int=0,val lastEvaluatedAtMs:Long=0L)
    private val file=AtomicFile(File(context.filesDir,"candle_research_v1.json"))
    private val gson=Gson()
    private var state:State?=null
    private val pending=linkedMapOf<String,Row>()
    private fun load():State=state?:runCatching{gson.fromJson(file.readFully().toString(Charsets.UTF_8),State::class.java)}
        .getOrNull()?.also{state=it}?:State().also{state=it}
    private fun save(s:State){
        val out=file.startWrite()
        try{out.write(gson.toJson(s).toByteArray(Charsets.UTF_8));file.finishWrite(out);state=s}
        catch(e:Throwable){file.failWrite(out);throw e}
    }
    data class Input(val symbol:String,val minutes:Int,val bars:List<FixedCandle>,val asOf:Long,val atr:Double?,val ltp:Double?)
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
        for(input in inputs){
            val (symbol,minutes,bars,asOf,atr,ltp)=input
            val session=P.sessionBars(bars,minutes,asOf)
            val step=minutes*60_000L
            val day=Instant.ofEpochMilli(asOf).atZone(P.india).toLocalDate()
            for(old in rows.values.filter{it.symbol==symbol&&it.minutes==minutes&&it.status in setOf("WATCH_TRIGGER","TRIGGERED","CENSORED_MISSING_BARS","CENSORED_GAP","CENSORED_SESSION_END")}.toList()){
                if(Instant.ofEpochMilli(old.detectedAtMs).atZone(P.india).toLocalDate()!=day){
                    continue // other sessions remain eligible for bounded replay
                }
                // Re-evaluate only the original horizon when later real bars fill a gap.
                // No new setup/alert or hindsight-derived entry is created.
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
                        if(!trigger)continue
                        // A gap beyond planned entry or crossing an exit in the
                        // trigger bar cannot establish an achievable fill/order.
                        val gap=m.side*(bar.open-m.entry)>0
                        if(gap||stop||target){r=r.copy(status="AMBIGUOUS_ENTRY");break}
                        r=r.copy(status="TRIGGERED",enteredAtMs=bar.ts);continue
                    }
                    if(stop&&target){r=r.copy(status="AMBIGUOUS_EXIT");break}
                    if(stop||target){
                        val price=if(stop) { if(m.side==1)minOf(m.stop,bar.open)else maxOf(m.stop,bar.open) } else m.target
                        r=r.copy(status=if(stop)"STOP_FIRST" else "TARGET_FIRST",exitPrice=price,
                            netPct=com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.net(m.side,m.entry,price));break
                    }
                }
                if(r.status in setOf("WATCH_TRIGGER","TRIGGERED")&&asOf>=end)
                    r=expire(r,asOf)
                rows[r.id]=r
            }
            if(!detectNew||now-asOf !in 0..120_000L)continue
            for(m in P.detect(bars,minutes,asOf,atr,ltp)){
                val id=""+symbol+"|"+minutes+"|"+m.barAtMs+"|"+m.pattern
                if(id in rows)continue
                val row=Row(id,symbol,minutes,now,m,referenceAtMs=asOf)
                rows[id]=row;fresh+=row
            }
        }
        val kept=rows.values.map{expire(it,now)}.sortedByDescending{it.detectedAtMs}.take(5000)
        // Avoid rewriting the complete journal if no setup or outcome changed.
        val next=if(inputs.isEmpty())prior.copy(rows=kept) else State(kept,inputs.map{it.symbol}.distinct().size,now)
        if(next.rows!=prior.rows)save(next) else state=next
        fresh.forEach{pending[it.id]=it}
        while(pending.size>200)pending.remove(pending.keys.first())
    }
    private fun expire(row:Row,now:Long):Row{
        if(row.status !in setOf("WATCH_TRIGGER","TRIGGERED"))return row
        val status=com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.expiry(
            row.detectedAtMs,row.minutes,row.lastBarAtMs,row.enteredAtMs!=null,now)?:return row
        return row.copy(status=status)
    }

    // Import observations only; no historic notifications or orders are replayed.
    @Synchronized fun restore(json:String):Int{
        val parsed=runCatching{gson.fromJson(json,Snapshot::class.java)}.getOrNull()?:return 0
        val prior=load()
        val rows=prior.rows.associateBy{it.id}.toMutableMap()
        var added=0
        for(r in parsed.rows.orEmpty().take(5000)){
            val valid=runCatching{
                r.symbol.matches(Regex("[A-Z0-9&.\\-]{1,30}"))&&r.minutes in setOf(1,3,5,15)&&
                    r.detectedAtMs>0&&r.referenceAtMs>0&&r.referenceAtMs<=r.detectedAtMs&&
                    r.id=="${r.symbol}|${r.minutes}|${r.match.barAtMs}|${r.match.pattern}"&&
                    r.match.side in setOf(-1,1)&&listOf(r.match.entry,r.match.target,r.match.stop).all{it.isFinite()&&it>0}&&
                    (if(r.match.side==1)r.match.stop<r.match.entry&&r.match.entry<r.match.target else r.match.target<r.match.entry&&r.match.entry<r.match.stop)&&
                    (r.netPct==null||r.netPct.isFinite())&&
                    (r.status in setOf("TARGET_FIRST","STOP_FIRST"))==(r.netPct!=null)&&
                    (r.netPct==null||r.exitPrice?.let{price->
                        com.multify.traderpro.engine.CandleOutcomeAccountingPolicy.net(r.match.side,r.match.entry,price)?.let{net->kotlin.math.abs(net-r.netPct)<1e-6}
                    }==true)
            }.getOrDefault(false)
            if(valid&&r.id !in rows){rows[r.id]=r;added++}
        }
        if(added>0)save(prior.copy(rows=rows.values.sortedByDescending{it.detectedAtMs}.take(5000)))
        return added
    }

    @Synchronized fun drainAlerts(now:Long):List<Row>{
        val result=pending.values.filter{now-it.detectedAtMs in 0..120_000L}
        pending.clear()
        return result
    }
    @Synchronized fun snapshot():Snapshot{
        evaluate(emptyList(),System.currentTimeMillis())
        val s=load()
        fun day(row:Row)=Instant.ofEpochMilli(row.detectedAtMs).atZone(P.india).toLocalDate()
        fun stat(pattern:String,minutes:Int,v:List<Row>):Stat{
            val closed=v.filter{it.status in setOf("TARGET_FIRST","STOP_FIRST")}.mapNotNull{it.netPct}
            val wins=closed.count{it>0};val losses=closed.count{it<0}
            return Stat(pattern,minutes,v.size,v.count{it.status=="TARGET_FIRST"},v.count{it.status=="STOP_FIRST"},
                v.size-closed.size,closed.takeIf{it.isNotEmpty()}?.average(),v.map{day(it)}.distinct().size,
                wins,losses,closed.count{it==0.0},v.count{it.status=="NO_ENTRY_OBSERVED"},
                v.count{it.status.startsWith("AMBIGUOUS")},v.count{it.status.startsWith("CENSORED")},
                v.count{it.status in setOf("WATCH_TRIGGER","TRIGGERED")},closed.filter{it>0}.sum(),
                closed.filter{it<0}.sum(),if(closed.isEmpty())null else wins*100.0/closed.size)
        }
        fun stats(rows:List<Row>)=rows.groupBy{it.match.pattern to it.minutes}.map{(key,v)->stat(key.first,key.second,v)}.sortedByDescending{it.events}
        val today=java.time.LocalDate.now(P.india)
        val weekStart=today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val todayRows=s.rows.filter{day(it)==today};val weekRows=s.rows.filter{day(it) in weekStart..today}
        return Snapshot(s.rows,stats(s.rows),s.evaluatedSymbols,s.lastEvaluatedAtMs,P.catalog,
            stats(todayRows),stats(weekRows),stat("All",0,s.rows),stat("Today",0,todayRows),stat("Week",0,weekRows))
    }
}
