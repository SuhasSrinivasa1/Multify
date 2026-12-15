package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

class ManualMisTargetPolicyTest {
    @Test fun longAndShortUseActualAverageFill() {
        assertEquals(503.0, ManualMisTargetPolicy.target(500.0, "LONG")!!, 1e-8)
        assertEquals(497.0, ManualMisTargetPolicy.target(500.0, "SHORT")!!, 1e-8)
        assertEquals(502.7988, ManualMisTargetPolicy.target(499.8, "LONG")!!, 1e-8)
        assertEquals(496.8012, ManualMisTargetPolicy.target(499.8, "SHORT")!!, 1e-8)
    }
    @Test fun exitsOnlyOnCorrectSideAtOrBeyondTarget() {
        assertTrue(ManualMisTargetPolicy.reached("LONG", 503.0, 503.0))
        assertFalse(ManualMisTargetPolicy.reached("LONG", 503.0, 502.99))
        assertTrue(ManualMisTargetPolicy.reached("SHORT", 497.0, 497.0))
        assertFalse(ManualMisTargetPolicy.reached("SHORT", 497.0, 497.01))
        assertTrue(ManualMisTargetPolicy.reached("LONG", 503.0, 505.0))
        assertTrue(ManualMisTargetPolicy.reached("SHORT", 497.0, 495.0))
    }
    @Test fun invalidOrUnverifiedInputsFailClosed() {
        assertNull(ManualMisTargetPolicy.target(0.0, "LONG"))
        assertNull(ManualMisTargetPolicy.target(Double.NaN, "SHORT"))
        assertNull(ManualMisTargetPolicy.target(500.0, "BUY"))
        assertFalse(ManualMisTargetPolicy.reached("LONG", null, 503.0))
        assertFalse(ManualMisTargetPolicy.reached("SHORT", 497.0, 0.0))
        assertFalse(ManualMisTargetPolicy.reached("LONG", 503.0, Double.POSITIVE_INFINITY))
    }
    @Test fun onlyNewManualMisLongRegimeOwnsNewTarget() {
        val v = ManualMisTargetPolicy.LONG_REGIME
        assertTrue(ManualMisTargetPolicy.ownsLong("MANUAL_HOLDING", "MIS", "LONG", v))
        assertFalse(ManualMisTargetPolicy.ownsLong("FIXED_HOLDING", "MIS", "LONG", v))
        assertFalse(ManualMisTargetPolicy.ownsLong("MANUAL_HOLDING", "CNC", "LONG", v))
        assertFalse(ManualMisTargetPolicy.ownsLong("MANUAL_HOLDING", "MIS", "LONG", "MANUAL_FIXED_LONG"))
    }
}
