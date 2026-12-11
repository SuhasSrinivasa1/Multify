package com.multify.traderpro.engine

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class WorkingRangeP3OutcomePolicyTest {
    private val entry = Instant.parse("2026-12-11T05:00:00Z").toEpochMilli()
    private fun sample(startMin: Int, endMin: Int, p: Double) =
        WorkingRangeP3OutcomePolicy.Sample(entry+startMin*60_000L,entry+endMin*60_000L,p)
    private fun study(samples: List<WorkingRangeP3OutcomePolicy.Sample>, h: Int=15) =
        WorkingRangeP3OutcomePolicy.study(entry,100.0,1.1161043030113955,1.0,samples,h)

    @Test fun noPreEntrySweepOrPostHorizonLeakage() {
        val r=study(listOf(sample(-1,1,103.0),sample(1,2,99.0),sample(13,14,100.0),sample(15,16,103.0)))
        assertEquals("STOP_FIRST",r["first_touch_sampled"])
        assertEquals(2,r["sample_count"])
        assertNull(r["first_target_at_ms"])
        assertEquals(true,r["mature"])
    }

    @Test fun targetAfterStopNeverConvertsLossToWin() {
        val r=study(listOf(sample(1,2,98.0),sample(3,4,102.0),sample(13,14,101.0)))
        assertEquals("STOP_FIRST",r["first_touch_sampled"])
        assertNotNull(r["first_target_at_ms"])
    }

    @Test fun insufficientCoverageIsCensoredAndDuplicateIsNotCounted() {
        val x=sample(1,2,100.6)
        val r=study(listOf(x,x))
        assertEquals(1,r["sample_count"])
        assertEquals(false,r["mature"])
        assertEquals(true,r["censored"])
        assertEquals("UNRESOLVED",r["first_touch_sampled"])
    }

    @Test fun noSyntheticPriceAfterMarketClose() {
        val late=Instant.parse("2026-12-11T09:55:00Z").toEpochMilli()
        val r=WorkingRangeP3OutcomePolicy.study(late,100.0,1.116,1.0,
            listOf(WorkingRangeP3OutcomePolicy.Sample(late+60_000,late+120_000,100.1)),15)
        assertEquals(false,r["mature"])
        assertEquals(true,r["censored"])
    }
}
