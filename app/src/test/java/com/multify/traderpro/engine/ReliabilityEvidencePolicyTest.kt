package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class ReliabilityEvidencePolicyTest {
    @Test fun emptyHeartbeatNeedsBothFreshEmptySnapshots(){
        val now=1_000_000L
        assertTrue(ReliabilityEvidencePolicy.verifiedEmpty(now,now-300_000,now-300_000,true,true))
        assertFalse(ReliabilityEvidencePolicy.verifiedEmpty(now,now-600_000,now-300_000,true,true))
        assertFalse(ReliabilityEvidencePolicy.verifiedEmpty(now,now-1,now+1,true,true))
        assertFalse(ReliabilityEvidencePolicy.verifiedEmpty(now,now-1,now-1,false,true))
        assertFalse(ReliabilityEvidencePolicy.verifiedEmpty(now,null,now-1,true,true))
    }
    @Test fun eventualTargetAfterStopIsNotAFirstTouchWin(){
        val row=ResearchOutcomeChronology("FIXED|1|ABC","FIXED","ABC",1,100.0,101.12,98.0)
        val stopped=ResearchOutcomeChronologyPolicy.observe(row,97.9,2,"SAMPLE")
        val later=ResearchOutcomeChronologyPolicy.observe(stopped,102.0,3,"SAMPLE")
        val counts=ReliabilityEvidencePolicy.firstTouchCounts(listOf(later))
        assertEquals(1,counts["target_ever"])
        assertEquals(0,counts["target_first"])
        assertEquals(1,counts["stop_first"])
        assertEquals(1,counts["target_after_stop"])
    }
    @Test fun beta403RequiresManualAction(){
        assertTrue(ReliabilityEvidencePolicy.betaAuthMessage(403).contains("manually"))
    }
    @Test fun explicitNewsEvidenceAndNegation(){
        assertEquals("POSITIVE",LiveNewsSentimentPolicy.classify("Company received an order","").sentiment)
        assertEquals("MIXED",LiveNewsSentimentPolicy.classify("Company has not secured an order","clarification").sentiment)
        assertEquals("NEUTRAL",LiveNewsSentimentPolicy.classify("Board meeting scheduled","").sentiment)
    }
}
