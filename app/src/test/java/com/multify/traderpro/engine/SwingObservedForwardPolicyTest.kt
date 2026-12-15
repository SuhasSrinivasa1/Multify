package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class SwingObservedForwardPolicyTest {
    private val p=SectionDailyOutcomePolicy
    @Test fun usesActualObservedPriceAndExactForwardSession(){
        val day="2026-12-10"
        val at=Instant.parse("2026-12-10T05:30:00Z").toEpochMilli()
        val sessions=listOf(day,"2026-12-11","2026-12-14","2026-12-15")
        val bars=sessions.drop(1).mapIndexed{i,d->SectionDailyOutcomePolicy.Bar(d,100.0,110.0,90.0,100.0+(i+1)*2)}
        val w=SectionDailyOutcomePolicy.Watch("Swing observed","ABC",at,day,"SWING_OBSERVED_3",100.0)
        assertEquals("WAIT",p.resolve(w,bars.dropLast(1),sessions).state)
        assertEquals("WAIT",p.resolve(w,bars.drop(1),sessions).state)
        val outcome=p.resolve(w,bars,sessions)
        assertEquals("2026-12-15",outcome.day)
        assertEquals(6.0,outcome.pct!!,1e-8)
        assertEquals("WAIT",p.resolve(w.copy(capturedAt=at-86400000),bars,sessions).state)
    }
}
