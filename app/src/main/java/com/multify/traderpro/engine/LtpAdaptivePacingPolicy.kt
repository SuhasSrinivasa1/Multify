package com.multify.traderpro.engine

/**
 * Transport-only AIMD pacing for Groww /ltp and Beta read-only live requests.
 * Account caps are upper bounds, not a promise of broker acceptance. Start below
 * the ceiling, cautiously approach it after clean minutes, and retreat on 429.
 * Per-account instances are managed by their own network governors.
 */
object LtpAdaptivePacingPolicy {
    const val START_GAP_MS = 1_300L
    const val MIN_GAP_MS = 950L
    const val MAX_GAP_MS = 8_000L
    const val CLEAN_WINDOW_MS = 120_000L
    private const val CLEAN_STEP_MS = 50L

    data class State(val gapMs: Long, val lastAdjustmentAtMs: Long, val cleanResponses: Int = 0)

    // Above the original starting gap, a fixed 50ms decrement can strand an
    // account at multi-second spacing for hours. Require actual successful
    // responses and the same clean window before bounded proportional recovery.
    // No change to the broker cooldown, 429 retreat, floor or category caps.
    fun onSuccess(current: State, nowMs: Long): State {
        if (nowMs < current.lastAdjustmentAtMs) return current
        val elapsed = nowMs-current.lastAdjustmentAtMs
        if (current.gapMs <= START_GAP_MS) {
            return if (elapsed >= CLEAN_WINDOW_MS)
                State((current.gapMs-CLEAN_STEP_MS).coerceAtLeast(MIN_GAP_MS),nowMs)
            else current
        }
        val count=(current.cleanResponses+1).coerceAtMost(20)
        if (elapsed < CLEAN_WINDOW_MS || count < 20) return current.copy(cleanResponses=count)
        val step=(current.gapMs/10).coerceIn(CLEAN_STEP_MS,500L)
        return State((current.gapMs-step).coerceAtLeast(START_GAP_MS),nowMs)
    }

    fun on429(current: State, nowMs: Long): State =
        State((current.gapMs * 2).coerceIn(START_GAP_MS, MAX_GAP_MS), nowMs)
}
