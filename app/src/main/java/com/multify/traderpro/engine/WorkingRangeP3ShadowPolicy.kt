package com.multify.traderpro.engine

/**
 * P3 read-only challenger labels for an already-completed Fixed evaluation.
 * Never consulted by Fixed/Working Range selection, order submission or exit.
 * All variants are hypotheses. No adaptive threshold writes and no API requests.
 * Outcome labels are joined later to independently sampled market paths.
 */
internal object WorkingRangeP3ShadowPolicy {
    internal fun evaluate(
        inputs: WorkingRangeCandidatePolicy.Inputs,
        rsiSlope: Double?,
        completedBarRangeAtr: Double?,
        lastCompletedBarAtMs: Long?,
        scanStartedAtMs: Long,
        observedAtMs: Long,
        observedBookStatus: String?
    ): Map<String, Any?> {
        val base = WorkingRangeCandidatePolicy.assess(inputs)
        val reject = base.reasons.toSet()
        fun valid(x: Double?) = x != null && x.isFinite()
        fun ge(x: Double?, min: Double) = valid(x) && x!! >= min
        fun le(x: Double?, max: Double) = valid(x) && x!! <= max
        fun replaceOnly(reason: String, condition: Boolean) =
            condition && reject.all { it == reason }
        val nearEma = valid(inputs.atr) && inputs.atr!! > 0 &&
            valid(inputs.ema9) && valid(inputs.ema20) && valid(inputs.ema50) &&
            inputs.ema9!! > inputs.ema20!! &&
            inputs.ema50!! - inputs.ema20!! <= 0.15 * inputs.atr!!
        val stable = replaceOnly("RSI_BELOW_75", ge(inputs.rsi, 65.0)) &&
            ge(rsiSlope, 0.0) && ge(completedBarRangeAtr, 0.0) &&
            le(completedBarRangeAtr, 2.0) && le(inputs.rvol, 5.0)
        val variants = linkedMapOf(
            "BASELINE" to base.matches,
            "RSI_70" to replaceOnly("RSI_BELOW_75", ge(inputs.rsi, 70.0)),
            "RSI_65" to replaceOnly("RSI_BELOW_75", ge(inputs.rsi, 65.0)),
            "GREEN_75" to replaceOnly("GREEN_VOLUME_SHARE_BELOW_80", ge(inputs.greenVolumeShare, 0.75)),
            "GREEN_70" to replaceOnly("GREEN_VOLUME_SHARE_BELOW_80", ge(inputs.greenVolumeShare, 0.70)),
            "TARGET_ATR_1_8" to replaceOnly("TARGET_REQUIREMENT_ABOVE_1_6_ATR", le(base.targetRequirementAtr, 1.8)),
            "TARGET_ATR_2_0" to replaceOnly("TARGET_REQUIREMENT_ABOVE_1_6_ATR", le(base.targetRequirementAtr, 2.0)),
            "EMA_NEAR_0_15_ATR" to replaceOnly("EMA9_20_50_NOT_ALIGNED", nearEma),
            "ACCEL_MAX_8" to (base.matches && le(inputs.volumeAcceleration, 8.0)),
            "ACCEL_MAX_10" to (base.matches && le(inputs.volumeAcceleration, 10.0)),
            "ACCEL_MAX_12" to (base.matches && le(inputs.volumeAcceleration, 12.0)),
            "VWAP_MAX_4" to (base.matches && le(base.vwapExtensionAtr, 4.0)),
            "VWAP_MAX_4_5" to (base.matches && le(base.vwapExtensionAtr, 4.5)),
            "MIN_60_MIN_TO_CLOSE" to (base.matches && ge(inputs.minutesToClose, 60.0)),
            "STABILIZATION_RSI65_RANGE2_RVOL5" to stable
        )
        return mapOf(
            "schema" to "working_range_p3_shadow_v1",
            "research_only" to true,
            "changes_selection_or_orders" to false,
            "extra_broker_calls" to 0,
            "scan_started_at_ms" to scanStartedAtMs,
            "client_observed_at_ms" to observedAtMs,
            "last_completed_15m_bar_at_ms" to lastCompletedBarAtMs,
            "baseline_rejection_reasons" to base.reasons,
            "variant_single_observation_pass" to variants,
            "confirmation_not_implied" to true,
            "outcome_pending_independent_market_path" to true,
            "observed_book_status_not_fill_guarantee" to observedBookStatus,
            "actual_5m_data_available" to false
        )
    }
}
