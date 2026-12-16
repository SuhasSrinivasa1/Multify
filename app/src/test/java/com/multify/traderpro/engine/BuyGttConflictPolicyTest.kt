package com.multify.traderpro.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuyGttConflictPolicyTest {
    @Test fun activeSameSymbolGttBlocksCaseInsensitively() {
        assertTrue(BuyGttConflictPolicy.hasActiveConflict("exideind", setOf("EXIDEIND")))
    }

    @Test fun unrelatedOrEmptyActiveGttSetDoesNotBlock() {
        assertFalse(BuyGttConflictPolicy.hasActiveConflict("EXIDEIND", setOf("TCS", "INFY")))
        assertFalse(BuyGttConflictPolicy.hasActiveConflict("EXIDEIND", emptySet()))
    }

    @Test fun blankSymbolFailsClosed() {
        assertTrue(BuyGttConflictPolicy.hasActiveConflict("  ", emptySet()))
    }
}
