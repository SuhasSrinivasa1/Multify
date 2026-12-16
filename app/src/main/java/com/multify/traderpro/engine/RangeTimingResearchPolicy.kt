package com.multify.traderpro.engine

/** UI/research warning only. Never changes Range qualification, confirmation or execution. */
internal object RangeTimingResearchPolicy {
    fun extended(vwapAtr:Double?,driftPct:Double?,rsiSlope:Double?):Boolean =
        (vwapAtr?.let{it.isFinite()&&it>4.0}==true) ||
        (driftPct?.let{it.isFinite()&&it>=0.5}==true && rsiSlope?.let{it.isFinite()&&it<0.0}==true)
}
