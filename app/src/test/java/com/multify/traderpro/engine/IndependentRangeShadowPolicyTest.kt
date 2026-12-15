package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class IndependentRangeShadowPolicyTest {
    private val p=IndependentRangeShadowPolicy
    private val at=Instant.parse("2026-12-15T05:30:00Z").toEpochMilli()
    @Test fun ranksOnlySharedUniverseAndValidPricesNotFixedSignals(){
        val rows=p.rank(mapOf("A" to 310.0,"B" to 330.0,"C" to 100.0,"D" to 400.0,"E" to 350.0),
            mapOf("A" to 300.0,"B" to 300.0,"C" to 80.0,"D" to 500.0,"E" to 200.0),setOf("A","B","C","D"))
        assertEquals(listOf("B","A"),rows.map{it.symbol})
    }
    @Test fun missingOrFutureHistoryNeverQualifies(){
        val candidate=IndependentRangeShadowPolicy.Candidate("ABC",320.0,3.0)
        assertNull(p.evaluate(candidate,emptyList(),at).decision)
        val future=FixedCandle(at+300_000L,300.0,310.0,299.0,305.0,100.0)
        assertEquals("STALE_OR_MISSING_COMPLETED_15M",p.evaluate(candidate,listOf(future),at).reason)
    }
    @Test fun insufficientCurrentSessionHistoryIsNotARejectionOrBuy(){
        val start=Instant.parse("2026-12-15T03:45:00Z").toEpochMilli()
        val bars=(0..8).map{FixedCandle(start+it*300_000L,300.0,310.0,299.0,305.0,100.0)}
        val asOf=start+45*60_000L
        val row=p.evaluate(IndependentRangeShadowPolicy.Candidate("ABC",320.0,3.0),bars,asOf)
        assertEquals("INSUFFICIENT_HISTORY",row.reason)
        assertNull(row.decision)
    }
}
