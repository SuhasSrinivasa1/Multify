package com.multify.traderpro.data.repository

import android.content.Context
import com.google.gson.Gson
import com.multify.traderpro.engine.CandleMarketDiscoveryPolicy
import java.time.LocalDate

/** Persisted independent full-universe Candle rotation and a strict research-only call budget. */
internal class CandleMarketDiscoveryStore(context:Context){
    data class Selection(
        val candidate:CandleMarketDiscoveryPolicy.Candidate,
        val marketBreadthPct:Double?,
        val candidatePoolSize:Int,
        val universeCount:Int,
        val quotedCount:Int,
        val sweepAtMs:Long
    )
    private data class State(
        val date:String="",
        val previousLtps:Map<String,Double> = emptyMap(),
        val baselineLtps:Map<String,Double> = emptyMap(),
        val lastSweepAtMs:Long=0L,
        val lastAttemptAtMs:Long=0L,
        val attempts:Int=0,
        val cursor:Int=0,
        val lastSampledAtMs:Map<String,Long> = emptyMap()
    )
    private val prefs=context.getSharedPreferences("candle_independent_discovery_v1",Context.MODE_PRIVATE)
    private val gson=Gson()
    private var cached:State?=null
    private fun load():State=cached?:runCatching{
        gson.fromJson(prefs.getString("state",""),State::class.java)
    }.getOrNull()?.also{cached=it}?:State().also{cached=it}
    private fun save(s:State){
        check(prefs.edit().putString("state",gson.toJson(s)).commit()){
            "Unable to persist independent Candle discovery state"
        }
        cached=s
    }
    @Synchronized fun select(
        date:LocalDate,
        current:Map<String,Double>,
        baseline:Map<String,Double>,
        sweepAtMs:Long,
        universe:Set<String>
    ):Selection?{
        if(sweepAtMs<=0L||current.isEmpty())return null
        val day=date.toString()
        val old=load()
        if(old.date!=day){
            // First valid full sweep seeds the independent baseline; no look-back is invented.
            save(State(date=day,previousLtps=current,baselineLtps=baseline.ifEmpty{current},
                lastSweepAtMs=sweepAtMs))
            return null
        }
        if(sweepAtMs<=old.lastSweepAtMs)return null
        val ranked=CandleMarketDiscoveryPolicy.rank(current,old.previousLtps,old.baselineLtps,universe)
        val due=ranked.candidates.filter{symbol->
            sweepAtMs-(old.lastSampledAtMs[symbol.symbol]?:0L)>=20L*60_000L
        }
        val pool=due.take(20)
        val selected=if(pool.isEmpty())null else pool[Math.floorMod(old.cursor,pool.size)]
        val pruned=old.lastSampledAtMs.filterValues{sampledAtMs->sweepAtMs-sampledAtMs<24L*60*60_000L}
        save(old.copy(previousLtps=current,lastSweepAtMs=sweepAtMs,lastSampledAtMs=pruned))
        return selected?.let{Selection(it,ranked.marketBreadthPct,ranked.candidates.size,
            ranked.universeCount,ranked.quotedCount,sweepAtMs)}
    }
    @Synchronized fun lastAttemptAtMs(date:LocalDate):Long{
        val s=load()
        return if(s.date==date.toString())s.lastAttemptAtMs else 0L
    }
    @Synchronized fun reserve(date:LocalDate,symbol:String,atMs:Long):Boolean{
        val s=load()
        if(s.date!=date.toString()||s.attempts>=8||
            (s.lastAttemptAtMs>0L&&atMs-s.lastAttemptAtMs<12L*60_000L))return false
        val normalized=symbol.trim().uppercase()
        if(normalized.isBlank())return false
        val samples=s.lastSampledAtMs+(normalized to atMs)
        save(s.copy(lastAttemptAtMs=atMs,attempts=s.attempts+1,cursor=s.cursor+1,
            lastSampledAtMs=samples))
        return true
    }
    @Synchronized fun dailyAttempts(date:LocalDate):Int{
        val s=load()
        return if(s.date==date.toString())s.attempts else 0
    }
}
