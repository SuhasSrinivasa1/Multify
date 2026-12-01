package com.multify.traderpro.engine

/** Research and idle monitoring only. No BUY/SELL authority. */
object ReliabilityEvidencePolicy {
    const val VERIFIED_EMPTY_HEARTBEAT_MS=10L*60_000L
    fun verifiedEmpty(now:Long,inventoryAt:Long?,gttAt:Long?,inventoryEmpty:Boolean,gttEmpty:Boolean):Boolean =
        inventoryEmpty&&gttEmpty&&inventoryAt!=null&&gttAt!=null&&
            now-inventoryAt in 0L until VERIFIED_EMPTY_HEARTBEAT_MS&&
            now-gttAt in 0L until VERIFIED_EMPTY_HEARTBEAT_MS
    fun firstTouchCounts(rows:List<ResearchOutcomeChronology>):Map<String,Int> = mapOf(
        "sampled_events" to rows.size,
        "target_ever" to rows.count{it.firstTargetObservedAtMs!=null},
        "target_first" to rows.count{it.firstTouch=="TARGET_OBSERVED_FIRST"},
        "stop_first" to rows.count{it.firstTouch=="STOP_OBSERVED_FIRST"},
        "target_after_stop" to rows.count{it.firstTouch=="STOP_OBSERVED_FIRST"&&it.firstTargetObservedAtMs!=null},
        "unresolved_or_ambiguous" to rows.count{it.firstTouch !in setOf("TARGET_OBSERVED_FIRST","STOP_OBSERVED_FIRST")})
    /** No implicit authentication retry or account switching. */
    fun betaAuthMessage(code:Int):String=when(code){
        401,403->"Beta authentication rejected (HTTP $code). Verify the separate Groww API key, TOTP and API access in Groww, then reconnect manually."
        429->"Beta authentication rate limited. Respect the broker cooldown before a manual reconnect."
        else->"Beta authentication failed (HTTP $code). Check broker access before reconnecting."
    }
}
