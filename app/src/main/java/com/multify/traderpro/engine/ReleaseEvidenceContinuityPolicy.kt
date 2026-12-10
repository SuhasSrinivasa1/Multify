package com.multify.traderpro.engine

import java.time.Instant
import java.time.ZoneId

/** Research provenance only. A last-trade timestamp is not an order-book timestamp or fill. */
object ReleaseEvidenceContinuityPolicy {
    private val india = ZoneId.of("Asia/Kolkata")
    fun lastTradeAtMs(raw: Long?, receivedAtMs: Long?): Long? {
        if (raw == null || receivedAtMs == null || receivedAtMs <= 0L) return null
        val ms = when (raw) {
            in 1_000_000_000L..9_999_999_999L -> raw * 1000L
            in 1_000_000_000_000L..9_999_999_999_999L -> raw
            else -> return null
        }
        if (ms > receivedAtMs || receivedAtMs - ms > 86_400_000L) return null
        if (Instant.ofEpochMilli(ms).atZone(india).toLocalDate() !=
            Instant.ofEpochMilli(receivedAtMs).atZone(india).toLocalDate()) return null
        return ms
    }
    fun validOffer(bid: Double?, offer: Double?): Double? =
        offer?.takeIf { it.isFinite() && it > 0.0 && bid != null &&
            bid.isFinite() && bid > 0.0 && bid <= it }

    data class Breadth(val matched: Int, val advancing: Int, val declining: Int,
        val unchanged: Int, val medianPct: Double?)
    fun breadth(baseline: Map<String,Double>, current: Map<String,Double>): Breadth {
        val moves = current.mapNotNull { (symbol,price) ->
            val first = baseline[symbol]
            if (first == null || !first.isFinite() || first <= 0 || !price.isFinite() || price <= 0) null
            else ((price / first - 1.0) * 100.0).takeIf { it.isFinite() }
        }.sorted()
        val mid = moves.size / 2
        val median = if (moves.isEmpty()) null else if (moves.size % 2 == 1) moves[mid]
            else (moves[mid-1] + moves[mid]) / 2
        return Breadth(moves.size, moves.count { it > 0 }, moves.count { it < 0 },
            moves.count { it == 0.0 }, median)
    }
    fun reminderDue(lastAt: Long, now: Long): Boolean =
        lastAt <= 0L || now < lastAt || now - lastAt >= 10 * 60_000L
}
