package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SectionDailyOutcomePolicyTest {
    private val p=SectionDailyOutcomePolicy
    private val at=Instant.parse("2026-12-10T05:30:00Z").toEpochMilli()
    private val d="2026-12-10"
    private val next="2026-12-11"
    private val bar=SectionDailyOutcomePolicy.Bar(d,100.0,108.0,99.0,105.0)
    @Test fun exactSessionReferenceAndMissingEvidence() {
        assertEquals(5.0,p.sessionMove(bar)!!,1e-8)
        assertEquals(5.0,p.referenceMove(bar,100.0,at)!!,1e-8)
        assertNull(p.referenceMove(bar,100.0,at,at+1))
        assertNull(p.referenceMove(bar.copy(day=next),100.0,at))
        assertNull(p.sessionMove(bar.copy(open=null)))
        assertEquals("PROFIT",p.pnlClass(100.0,110.0))
        assertEquals("LOSS",p.pnlClass(100.0,90.0))
        assertEquals("UNKNOWN",p.pnlClass(100.0,null))
    }
    @Test fun prospectiveNextSessionUsesExactFirstSavedDay() {
        val w=SectionDailyOutcomePolicy.Watch("FII BUY","ABC",at,d,"NEXT_SESSION")
        assertEquals("WAIT",p.resolve(w,listOf(bar),listOf(d)).state)
        assertEquals("WAIT",p.resolve(w,listOf(bar.copy(day="2026-12-14")),listOf(d,next,"2026-12-14")).state)
        val r=p.resolve(w,listOf(bar.copy(day=next)),listOf(d,next))
        assertEquals("COMPLETE",r.state)
        assertEquals(5.0,r.pct!!,1e-8)
    }
    @Test fun swingTouchIsNotProfitOrFill() {
        val w=SectionDailyOutcomePolicy.Watch("Swing","ABC",at,d,"SWING_TOUCH",100.0)
        val result=p.resolve(w,listOf(bar.copy(day=next)),listOf(d,next))
        assertEquals("REACHED",result.state);assertNull(result.pct)
        assertEquals("GAPPED_BELOW_REVIEW",p.resolve(w,listOf(bar.copy(day=next,high=99.0,low=95.0,close=98.0)),listOf(d,next)).state)
        assertEquals("WAIT",p.resolve(w,listOf(bar.copy(day=next,high=null)),listOf(d,next)).state)
    }
    @Test fun signalCloseNeverUsesTomorrow() {
        val w=SectionDailyOutcomePolicy.Watch("Fixed","ABC",at,d,"SIGNAL_CLOSE",100.0)
        assertEquals("WAIT",p.resolve(w,listOf(bar.copy(day=next)),listOf(d,next)).state)
        assertEquals("COMPLETE",p.resolve(w,listOf(bar),listOf(d)).state)
    }
}
