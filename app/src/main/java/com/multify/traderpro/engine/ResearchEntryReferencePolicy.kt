package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Display-only watch references. Never authorizes BUY, SELL, GTT or model promotion. */
object ResearchEntryReferencePolicy {
    data class Reference(val price: Double?, val source: String)
    private val india = ZoneId.of("Asia/Kolkata")
    private fun positive(v: Double?): Double? = v?.takeIf { it.isFinite() && it > 0.0 }
    fun resolve(
        symbol: String, nowMs: Long, marketOpen: Boolean, pulsePrice: Double?, pulseAtMs: Long,
        eodPrice: Double?, eodDay: String, pullback: Double? = null,
        eventPrice: Double? = null, eventAtMs: Long? = null, eventSeenAtMs: Long? = null, preferEodPullback: Boolean = false
    ): Reference {
        if (symbol.isBlank() || symbol.contains(':') || nowMs <= 0L) return Reference(null, "No mapped NSE price")
        val today = Instant.ofEpochMilli(nowMs).atZone(india).toLocalDate()
        val pulse = positive(pulsePrice)
        val freshPulse = marketOpen && pulse != null && pulseAtMs > 0L &&
            nowMs-pulseAtMs in 0L..180_000L &&
            Instant.ofEpochMilli(pulseAtMs).atZone(india).toLocalDate()==today
        if (freshPulse && !preferEodPullback) return Reference(pulse, "Recent sweep · client observation, not a fill")
        val close = positive(eodPrice)
        val date = runCatching { LocalDate.parse(eodDay) }.getOrNull()
        if (close != null && date != null && ChronoUnit.DAYS.between(date,today) in 0L..7L &&
            !(marketOpen && date==today)) {
            val support = positive(pullback)?.takeIf { it <= close && (!freshPulse || pulse == null || it <= pulse) }
            if (freshPulse && support==null) return Reference(pulse, "Recent sweep · client observation, not a fill")
            return Reference(support ?: close, if(support!=null) "EOD pullback watch · $eodDay" else "EOD watch reference · $eodDay")
        }
        if (freshPulse) return Reference(pulse, "Recent sweep · client observation, not a fill")
        val event = positive(eventPrice)
        if(event!=null && eventAtMs!=null && eventSeenAtMs!=null && eventSeenAtMs>0L &&
            eventAtMs>=eventSeenAtMs && eventAtMs<=nowMs && eventAtMs-eventSeenAtMs<=300_000L)
            return Reference(event, "Historical post-news sample · "+Instant.ofEpochMilli(eventAtMs).atZone(india).toLocalDate())
        return Reference(null, "No verified price reference")
    }
}
