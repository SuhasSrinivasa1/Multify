package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class WorkingRangeEvidenceGateTest{
    @Test fun droppedGenerationCannotAuthorizeNewEntry(){
        assertTrue(WorkingRangeEvidenceGate.ready(100,0))
        assertFalse(WorkingRangeEvidenceGate.ready(100,100))
        assertFalse(WorkingRangeEvidenceGate.ready(100,200))
        assertTrue(WorkingRangeEvidenceGate.ready(300,200))
    }
    @Test fun priorQualificationCannotBridgeKnownMissingEvidence(){
        assertFalse(WorkingRangeEvidenceGate.canConfirm(100,200))
        assertFalse(WorkingRangeEvidenceGate.canConfirm(200,200))
        assertTrue(WorkingRangeEvidenceGate.canConfirm(300,200))
        assertTrue(WorkingRangeEvidenceGate.canConfirm(100,0))
    }
}
