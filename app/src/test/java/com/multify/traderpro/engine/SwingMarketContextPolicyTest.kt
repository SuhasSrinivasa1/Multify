package com.multify.traderpro.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class SwingMarketContextPolicyTest {
    @Test fun supportiveRequiresDailyAndFiveDayAlignmentAndBreadth() {
        val f=mapOf("nifty_eod_move_pct" to 0.4,"sector_eod_move_pct" to 0.7,
            "nifty_5d_move_pct" to 1.2,"sector_5d_move_pct" to 0.9,"sector_peer_breadth_pct" to 62.0)
        assertEquals("SUPPORTIVE",SwingMarketContextPolicy.classify(f).code)
    }
    @Test fun negativeNiftyAndSectorAreReportedAsHeadwind() {
        val f=mapOf("nifty_eod_move_pct" to -0.3,"sector_eod_move_pct" to -0.8)
        assertEquals("HEADWIND",SwingMarketContextPolicy.classify(f).code)
    }
    @Test fun missingOrMixedDataNeverPretendsToBeSupportive() {
        assertEquals("UNKNOWN",SwingMarketContextPolicy.classify(emptyMap()).code)
        val f=mapOf("nifty_eod_move_pct" to 0.5,"sector_eod_move_pct" to 0.3,
            "nifty_5d_move_pct" to -0.2,"sector_5d_move_pct" to 0.5,"sector_peer_breadth_pct" to 70.0)
        assertEquals("MIXED",SwingMarketContextPolicy.classify(f).code)
    }
}
