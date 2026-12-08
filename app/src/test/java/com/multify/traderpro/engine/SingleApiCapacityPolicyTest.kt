package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class SingleApiCapacityPolicyTest {
    @Test fun entireUniverseFitsNominalBudgetWithoutBorrowingProtection(){
        val p=SingleApiCapacityPolicy.plan(3600,48,90_000)
        assertEquals(72,p.batches)
        assertEquals(80.0,p.livePerMinute,1e-9)
        assertEquals(32.0,p.historyPerMinute,1e-9)
        assertTrue(p.fitsNominalBudget)
        assertEquals(120,GrowwApiBudgetPolicy.SELL_MONITOR_RESERVED_PER_MINUTE)
    }
    @Test fun excessiveHistoryDoesNotFit(){
        assertFalse(SingleApiCapacityPolicy.plan(3600,48,60_000).fitsNominalBudget)
    }
    @Test fun rejectsStaleAndBetaTokens(){
        assertTrue(SingleApiCapacityPolicy.alphaTokenMatches("alpha","alpha"))
        assertFalse(SingleApiCapacityPolicy.alphaTokenMatches("beta","alpha"))
        assertFalse(SingleApiCapacityPolicy.alphaTokenMatches("",null))
    }
}
