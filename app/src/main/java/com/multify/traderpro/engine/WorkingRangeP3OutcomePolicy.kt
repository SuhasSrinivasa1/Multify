package com.multify.traderpro.engine

/**
 * Independent broad-sweep outcome study. These are sampled LTP observations,
 * never exchange ticks, actual fills, live position state or trading signals.
 * Use sweep START to exclude pre-confirmation samples and sweep END as a
 * conservative observation timestamp. Never backfill a missing price as zero.
 */
internal object WorkingRangeP3OutcomePolicy {
    data class Sample(val sweepStartMs: Long, val sweepEndMs: Long, val price: Double)

    fun study(
        confirmedAtMs: Long, entryPrice: Double, targetPct: Double, stopPct: Double,
        samples: List<Sample>, horizonMinutes: Int
    ): Map<String, Any?> {
        val duration = horizonMinutes * 60_000L
        val end = confirmedAtMs + duration
        val validEntry = confirmedAtMs > 0L && entryPrice.isFinite() && entryPrice > 0 &&
            targetPct.isFinite() && targetPct > 0 && stopPct.isFinite() && stopPct > 0 &&
            horizonMinutes > 0
        val date = if (confirmedAtMs > 0L) java.time.Instant.ofEpochMilli(confirmedAtMs)
            .atZone(java.time.ZoneId.of("Asia/Kolkata")).toLocalDate() else null
        val close = date?.atTime(15,30)?.atZone(java.time.ZoneId.of("Asia/Kolkata"))
            ?.toInstant()?.toEpochMilli() ?: 0L
        val path = if (validEntry) samples.asSequence()
            .filter { it.price.isFinite() && it.price > 0 && it.sweepStartMs > confirmedAtMs &&
                it.sweepEndMs >= it.sweepStartMs && it.sweepEndMs <= minOf(end, close) }
            .distinctBy { it.sweepStartMs to it.sweepEndMs }
            .sortedBy { it.sweepEndMs }.toList() else emptyList()
        val target = path.firstOrNull { it.price >= entryPrice * (1 + targetPct / 100.0) }
        val stop = path.firstOrNull { it.price <= entryPrice * (1 - stopPct / 100.0) }
        val first = when {
            target != null && stop != null && target.sweepEndMs == stop.sweepEndMs -> "AMBIGUOUS"
            target != null && (stop == null || target.sweepEndMs < stop.sweepEndMs) -> "TARGET_FIRST"
            stop != null && (target == null || stop.sweepEndMs < target.sweepEndMs) -> "STOP_FIRST"
            else -> "UNRESOLVED"
        }
        val mature = validEntry && end <= close && path.any { it.sweepEndMs >= end - 180_000L }
        val moves = path.map { (it.price / entryPrice - 1) * 100 }
        return mapOf(
            "horizon_minutes" to horizonMinutes,
            "mature" to mature,
            "censored" to !mature,
            "sample_count" to path.size,
            "first_touch_sampled" to first,
            "first_target_at_ms" to target?.sweepEndMs,
            "first_stop_at_ms" to stop?.sweepEndMs,
            "first_plus_050_at_ms" to path.firstOrNull { it.price >= entryPrice * 1.005 }?.sweepEndMs,
            "first_plus_055_at_ms" to path.firstOrNull { it.price >= entryPrice * 1.0055 }?.sweepEndMs,
            "mfe_pct" to moves.maxOrNull()?.coerceAtLeast(0.0),
            "mae_pct" to moves.minOrNull()?.coerceAtMost(0.0),
            "last_sample_at_ms" to path.lastOrNull()?.sweepEndMs,
            "last_sample_price" to path.lastOrNull()?.price,
            "entry_reference_not_fill" to true,
            "no_intrabar_order_or_realized_pnl_claim" to true
        )
    }
}
