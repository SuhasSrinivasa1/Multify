package com.multify.traderpro.ui.screens

import com.multify.traderpro.data.repository.EquityResearchSnapshot
import com.multify.traderpro.engine.ResearchEntryReferencePolicy
import com.multify.traderpro.engine.SwingPullbackResearchPolicy
import com.multify.traderpro.engine.NseEquitySessionCalendar
import java.time.Instant
import java.time.ZoneId

/** Reuses local snapshots; no additional market requests. */
internal fun researchEntryReference(
    snapshot: EquityResearchSnapshot, symbol: String, preferPullback: Boolean = false,
    eventPrice: Double? = null, eventAtMs: Long? = null, eventSeenAtMs: Long? = null, preferEodPullback: Boolean = false
): ResearchEntryReferencePolicy.Reference {
    val now=System.currentTimeMillis()
    val open=NseEquitySessionCalendar.isOpen(Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Kolkata")))
    val close=snapshot.entryEodCloses[symbol]
    val row=if(preferPullback) snapshot.largeCaps.firstOrNull { it.symbol==symbol } else null
    val pullback=row?.takeIf{close!=null && kotlin.math.abs(it.close-close)<0.000001}
        ?.let{SwingPullbackResearchPolicy.evaluate(it.close,it.ema20,it.ema50)?.preferred}
    return ResearchEntryReferencePolicy.resolve(symbol,now,open,snapshot.entryPulsePrices[symbol],
        snapshot.currentPulseAtMs,close,snapshot.latestDay,pullback,eventPrice,eventAtMs,eventSeenAtMs,preferEodPullback)
}
