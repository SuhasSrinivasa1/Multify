package com.multify.traderpro.engine

/** Event-only swing zone alerting from completed Fixed full-market sweeps. Never authorizes an order. */
object SwingEntryAlertPolicy {
    const val MAX_SWEEP_AGE_MS = 180_000L
    enum class Decision { INCOMPLETE_SWEEP, STALE_SWEEP, INVALID_ZONE, NO_QUOTE, WATCHING, ZONE_REACHED, INVALIDATED, ALREADY_ALERTED }

    fun decide(completedSweep:Boolean,sweepCompletedAtMs:Long,nowMs:Long,price:Double?,
        lower:Double,upper:Double,state:String):Decision {
        if(!completedSweep)return Decision.INCOMPLETE_SWEEP
        val age=nowMs-sweepCompletedAtMs
        if(sweepCompletedAtMs<=0L||age !in 0L..MAX_SWEEP_AGE_MS)return Decision.STALE_SWEEP
        if(!lower.isFinite()||!upper.isFinite()||lower<=0.0||upper<lower)return Decision.INVALID_ZONE
        if(price==null||!price.isFinite()||price<=0.0)return Decision.NO_QUOTE
        if(state in setOf("INVALIDATED_BELOW_EMA20","INVALIDATED_SETUP_CHANGED"))return Decision.INVALIDATED
        if(price<lower)return Decision.INVALIDATED
        if(state in setOf("ALERTED","ALERTED_THEN_INVALIDATED"))return Decision.ALREADY_ALERTED
        return if(price<=upper)Decision.ZONE_REACHED else Decision.WATCHING
    }
}
