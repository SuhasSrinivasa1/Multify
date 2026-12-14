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
        val unresolved:Int,val meanNetPct:Double?,val independentSessions:Int)
    data class Snapshot(val rows:List<Row>,val stats:List<Stat>,val evaluatedSymbols:Int,
        val lastEvaluatedAtMs:Long,val catalog:List<P.Spec>,val todayStats:List<Stat>,val weekStats:List<Stat>)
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
    @Synchronized fun evaluate(inputs:List<Input>,now:Long){
        if(inputs.isEmpty())return
        val prior=load()
        val rows=prior.rows.associateBy{it.id}.toMutableMap()
        val fresh=mutableListOf<Row>()
        for(input in inputs){
            val (symbol,minutes,bars,asOf,atr,ltp)=input
            val session=P.sessionBars(bars,minutes,asOf)
            val step=minutes*60_000L
            val day=Instant.ofEpochMilli(asOf).atZone(P.india).toLocalDate()
            for(old in rows.values.filter{it.symbol==symbol&&it.minutes==minutes&&it.status in setOf("WATCH_TRIGGER","TRIGGERED")}.toList()){
                if(Instant.ofEpochMilli(old.detectedAtMs).atZone(P.india).toLocalDate()!=day){
                    rows[old.id]=old.copy(status="CENSORED_SESSION_END");continue
                }
                var r=old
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
                            netPct=m.side*(price/m.entry-1)*100-.30);break
                    }
                }
                if(r.status in setOf("WATCH_TRIGGER","TRIGGERED")&&asOf>=end)
                    r=r.copy(status="CENSORED_HORIZON")
                rows[r.id]=r
            }
            if(now-asOf !in 0..120_000L)continue
            for(m in P.detect(bars,minutes,asOf,atr,ltp)){
                val id=""+symbol+"|"+minutes+"|"+m.barAtMs+"|"+m.pattern
                if(id in rows)continue
                val row=Row(id,symbol,minutes,now,m,referenceAtMs=asOf)
                rows[id]=row;fresh+=row
            }
        }
        val kept=rows.values.sortedByDescending{it.detectedAtMs}.take(5000)
        save(State(kept,inputs.map{it.symbol}.distinct().size,now))
        fresh.forEach{pending[it.id]=it}
        while(pending.size>200)pending.remove(pending.keys.first())
    }
    @Synchronized fun drainAlerts(now:Long):List<Row>{
        val result=pending.values.filter{now-it.detectedAtMs in 0..120_000L}
        pending.clear()
        return result
    }
    @Synchronized fun snapshot():Snapshot{
        val s=load()
        fun day(row:Row)=Instant.ofEpochMilli(row.detectedAtMs).atZone(P.india).toLocalDate()
        fun stats(rows:List<Row>)=rows.groupBy{it.match.pattern to it.minutes}.map{(key,v)->
            val closed=v.mapNotNull{it.netPct}
            Stat(key.first,key.second,v.size,v.count{it.status=="TARGET_FIRST"},v.count{it.status=="STOP_FIRST"},
                v.count{it.netPct==null},closed.takeIf{it.isNotEmpty()}?.average(),v.map{day(it)}.distinct().size)
        }.sortedByDescending{it.events}
        val today=java.time.LocalDate.now(P.india)
        val weekStart=today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        return Snapshot(s.rows,stats(s.rows),s.evaluatedSymbols,s.lastEvaluatedAtMs,P.catalog,
            stats(s.rows.filter{day(it)==today}),stats(s.rows.filter{day(it) in weekStart..today}))
    }
}
