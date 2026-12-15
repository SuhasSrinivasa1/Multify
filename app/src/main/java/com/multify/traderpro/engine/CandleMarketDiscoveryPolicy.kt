package com.multify.traderpro.engine

import kotlin.math.abs

/**
 * Independent Candle candidate discovery from a complete shared NSE LTP snapshot.
 * It never accepts Fixed recommendations, ranks, factor scores or shadow references.
 */
object CandleMarketDiscoveryPolicy {
    data class Candidate(
        val symbol:String,
        val ltp:Double,
        val pulsePct:Double,
        val sinceBaselinePct:Double,
        val direction:String,
        val discoveryScore:Double
    )
    data class Result(
        val candidates:List<Candidate>,
        val marketBreadthPct:Double?,
        val universeCount:Int,
        val quotedCount:Int
    )

    fun rank(
        current:Map<String,Double>,
        previous:Map<String,Double>,
        baseline:Map<String,Double>,
        universe:Set<String>
    ):Result {
        val valid=universe.asSequence().map{it.trim().uppercase(java.util.Locale.US)}
            .filter{it.isNotBlank()}.distinct().mapNotNull{symbol->
                val now=current[symbol]?.takeIf{it.isFinite()&&it>0}?:return@mapNotNull null
                val open=baseline[symbol]?.takeIf{it.isFinite()&&it>0}?:return@mapNotNull null
                val old=previous[symbol]?.takeIf{it.isFinite()&&it>0}?:return@mapNotNull null
                Triple(symbol,now,Pair(old,open))
            }.toList()
        if(valid.isEmpty())return Result(emptyList(),null,universe.size,0)
        val advancing=valid.count{(_,now,refs)->now>refs.second}
        val breadth=advancing*100.0/valid.size
        val candidates=valid.mapNotNull{(symbol,ltp,refs)->
            val pulse=(ltp/refs.first-1.0)*100.0
            val base=(ltp/refs.second-1.0)*100.0
            if(!pulse.isFinite()||!base.isFinite())return@mapNotNull null
            if(abs(pulse)<0.08&&abs(base)<0.35)return@mapNotNull null
            val sameDirection=pulse==0.0||base==0.0||(pulse>0.0&&base>0.0)||(pulse<0.0&&base<0.0)
            // Discovery prefilter only. This is not a pattern score or a trade signal.
            val score=(abs(pulse)*0.65+abs(base)*0.35)*(if(sameDirection)1.10 else 0.90)
            Candidate(symbol,ltp,pulse,base,
                when{pulse>0.0&&base>=0.0->"UP";pulse<0.0&&base<=0.0->"DOWN";else->"MIXED"},
                score)
        }.sortedWith(compareByDescending<Candidate>{it.discoveryScore}.thenBy{it.symbol})
        return Result(candidates,breadth,universe.size,valid.size)
    }
}
