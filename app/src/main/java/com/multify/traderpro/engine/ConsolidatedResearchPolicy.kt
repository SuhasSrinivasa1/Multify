package com.multify.traderpro.engine

/** Research only; never supplies live Fixed inputs or order eligibility. */
internal object ConsolidatedResearchPolicy {
    fun completedBars(bars: List<FixedCandle>, asOf: Long, minutes: Int = 15): List<FixedCandle> {
        if (asOf <= 0 || minutes !in setOf(5,15)) return emptyList()
        val step = minutes * 60_000L
        return bars.filter { it.ts > 0 && it.ts <= asOf-step &&
            it.open.isFinite() && it.high.isFinite() && it.low.isFinite() &&
            it.close.isFinite() && it.volume.isFinite() && it.volume >= 0 &&
            it.low > 0 && it.high >= maxOf(it.open,it.close,it.low) &&
            it.low <= minOf(it.open,it.close) }
            .groupBy { it.ts }.values.mapNotNull { group ->
                group.first().takeIf { row -> group.all { it == row } }
            }.sortedBy { it.ts }
    }
    fun barProgress(first: Long?, next: Long?): String = when {
        first == null || next == null || first <= 0 || next <= 0 -> "MISSING"
        next < first -> "OUT_OF_ORDER"
        next == first -> "SAME_COMPLETED_BAR"
        else -> "NEW_COMPLETED_BAR"
    }
    fun volumeQuality(rvol: Double?): String = when {
        rvol == null || !rvol.isFinite() || rvol < 0 -> "UNKNOWN"
        rvol < 1.0 -> "LOW_PARTICIPATION"
        else -> "RVOL_AT_LEAST_ONE"
    }
    fun spreadQuality(spread: Double?): String = when {
        spread == null || !spread.isFinite() || spread < 0 -> "UNKNOWN"
        spread > 35 -> "WIDE_SPREAD"
        else -> "WITHIN_35_BPS"
    }
    fun prefetchReason(dueIn: Long, estimated: Long, busy: Boolean): String = when {
        busy -> "FOREGROUND_OR_PROTECTION"
        dueIn <= 0 -> "NEXT_SCAN_ALREADY_DUE"
        dueIn < 20_000L -> "INSUFFICIENT_HEADROOM"
        estimated > dueIn -> "ESTIMATED_SWEEP_EXCEEDS_HEADROOM"
        else -> "POSSIBLE"
    }
    fun sweepLowerBound(batches: Int, gapMs: Long): Long =
        (batches.coerceAtLeast(1)-1L)*gapMs.coerceAtLeast(0)
}
