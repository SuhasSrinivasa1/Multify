package com.multify.traderpro.engine

/** Research-only directional arbitration. Provisional thresholds, not an execution policy. */
internal object CandleOneSidePolicy {
    const val VERSION = "CANDLE_ONE_SIDE_V10007"
    const val EPISODE_MS = 60 * 60_000L
    data class Candidate(val match:CandleResearchPolicy.Match,val minutes:Int,val asOf:Long)
    data class Score(val candidate:Candidate,val support:Int,val oppose:Int,val evidence:String,
                     val eligible:Boolean) {
        val margin:Int get()=support-oppose
    }
    data class Decision(val chosen:Score?,val reason:String,val scores:List<Score>)

    fun overlaps(a:Long,b:Long):Boolean = a>0 && b>0 && kotlin.math.abs(a-b)<EPISODE_MS
    private fun trend(v:String)=when(v){"UPTREND"->1;"DOWNTREND"->-1;else->0}
    private fun sign(v:Double?,deadband:Double):Int =
        if(v==null||!v.isFinite())0 else if(v>deadband)1 else if(v < -deadband)-1 else 0

    fun score(c:Candidate):Score {
        val m=c.match
        val h=m.historicalContext
        val rsi=h?.rsi14
        val slope=h?.rsiSlope
        val rsiVote=if(rsi==null||slope==null||!rsi.isFinite()||!slope.isFinite())0
            else if(rsi>=55&&slope>0.1)1 else if(rsi<=45&&slope < -0.1)-1 else 0
        val macd=h?.macdHistogramSlope?.takeIf{it.isFinite()&&m.atr.isFinite()&&m.atr>0}?.div(m.atr)
        val votes=linkedMapOf("prior_trend" to trend(m.trendRegime),
            "vwap" to sign(m.vwapDistanceAtr,.25),"rsi" to rsiVote,
            "macd_slope_atr" to sign(macd,.01),"companion_trend" to trend(m.companionTrend))
        val support=votes.values.count{it==m.side}
        val oppose=votes.values.count{it == -m.side}
        val momentum=rsiVote==m.side||votes["macd_slope_atr"]==m.side
        val structure=votes["prior_trend"]==m.side||votes["vwap"]==m.side
        // Missing/neutral is not a vote. A contrary known companion trend vetoes the watch.
        val eligible=m.side in setOf(-1,1)&&support>=3&&support-oppose>=2&&momentum&&structure&&
            votes["companion_trend"] != -m.side && (h?.minutesToClose?:0)>=c.minutes
        return Score(c,support,oppose,votes.entries.joinToString(";"){it.key+"="+it.value}+
            ";rvol="+(m.relativeVolume?.toString()?:"UNKNOWN"),eligible)
    }

    fun select(candidates:List<Candidate>):Decision {
        val scores=candidates.map(::score)
        val eligible=scores.filter{it.eligible}
        if(eligible.isEmpty())return Decision(null,if(scores.isEmpty())"NO_PATTERN" else "WEAK_OR_MIXED_EVIDENCE",scores)
        if(eligible.map{it.candidate.match.side}.distinct().size>1)
            return Decision(null,"CROSS_TIMEFRAME_OR_PATTERN_CONFLICT",scores)
        val best=eligible.sortedWith(compareByDescending<Score>{it.margin}
            .thenByDescending{it.support}.thenByDescending{it.candidate.match.qualityScore?:-1}
            .thenByDescending{it.candidate.match.relativeVolume?.takeIf{v->v.isFinite()}?:-1.0}
            .thenByDescending{it.candidate.minutes}.thenByDescending{it.candidate.asOf}
            .thenBy{it.candidate.match.pattern}).first()
        return Decision(best,"SELECTED",scores)
    }
}
