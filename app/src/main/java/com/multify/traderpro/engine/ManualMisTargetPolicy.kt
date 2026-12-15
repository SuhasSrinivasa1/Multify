package com.multify.traderpro.engine

/**
 * Manual NSE MIS only. Gross price target, not guaranteed net profit.
 * Set from verified average entry fill, never an indicative quote.
 * The existing broker SL-M and reconciled single-exit lifecycle stay authoritative.
 */
object ManualMisTargetPolicy {
    const val TARGET_PCT = 0.60
    const val LONG_REGIME = "MANUAL_MIS_LONG_060"
    const val EXIT_REASON = "MANUAL_MIS_TARGET_060"

    fun target(entry: Double, side: String): Double? {
        if (!entry.isFinite() || entry <= 0.0) return null
        val factor = when (side) {
            "LONG" -> 1.0 + TARGET_PCT / 100.0
            "SHORT" -> 1.0 - TARGET_PCT / 100.0
            else -> return null
        }
        return (entry * factor).takeIf { it.isFinite() && it > 0.0 }
    }

    fun reached(side: String, target: Double?, observedPrice: Double): Boolean {
        if (target == null || !target.isFinite() || target <= 0.0 ||
            !observedPrice.isFinite() || observedPrice <= 0.0) return false
        return when (side) {
            "LONG" -> observedPrice >= target - 1e-9
            "SHORT" -> observedPrice <= target + 1e-9
            else -> false
        }
    }

    fun ownsLong(engine: String, product: String, side: String, regime: String): Boolean =
        engine == "MANUAL_HOLDING" && product == "MIS" && side == "LONG" && regime == LONG_REGIME
}
