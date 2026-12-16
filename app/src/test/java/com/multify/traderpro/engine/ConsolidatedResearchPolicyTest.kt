package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

class ConsolidatedResearchPolicyTest {
    @Test fun completedBarsExcludeFutureAndConflicts() {
        val a=FixedCandle(900000L,100.0,102.0,99.0,101.0,50.0)
        val b=a.copy(ts=1800000L)
        assertEquals(listOf(a),ConsolidatedResearchPolicy.completedBars(listOf(a,b),1800000L))
        assertTrue(ConsolidatedResearchPolicy.completedBars(listOf(a,a.copy(close=100.0)),1800000L).isEmpty())
    }
    @Test fun labelsAreConservative() {
        assertEquals("SAME_COMPLETED_BAR",ConsolidatedResearchPolicy.barProgress(1L,1L))
        assertEquals("NEW_COMPLETED_BAR",ConsolidatedResearchPolicy.barProgress(1L,2L))
        assertEquals("MISSING",ConsolidatedResearchPolicy.barProgress(null,2L))
        assertEquals("LOW_PARTICIPATION",ConsolidatedResearchPolicy.volumeQuality(0.46))
        assertEquals("UNKNOWN",ConsolidatedResearchPolicy.volumeQuality(null))
        assertEquals("WIDE_SPREAD",ConsolidatedResearchPolicy.spreadQuality(36.0))
        assertEquals("UNKNOWN",ConsolidatedResearchPolicy.spreadQuality(null))
        assertEquals("ESTIMATED_SWEEP_EXCEEDS_HEADROOM",ConsolidatedResearchPolicy.prefetchReason(45000,82000,false))
        assertEquals(576000L,ConsolidatedResearchPolicy.sweepLowerBound(73,8000))
    }
}
