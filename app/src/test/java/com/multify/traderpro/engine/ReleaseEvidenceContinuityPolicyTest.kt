package com.multify.traderpro.engine
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
class ReleaseEvidenceContinuityPolicyTest {
    private val p = ReleaseEvidenceContinuityPolicy
    private val now = Instant.parse("2026-12-10T05:30:00Z").toEpochMilli()
    @Test fun timestampDoesNotInventOrAcceptFuture() {
        assertEquals(now-1000L,p.lastTradeAtMs((now-1000L)/1000L,now))
        assertEquals(now-1000L,p.lastTradeAtMs(now-1000L,now))
        assertNull(p.lastTradeAtMs(now+1L,now))
        assertNull(p.lastTradeAtMs(42L,now))
        assertNull(p.lastTradeAtMs(now-86400000L,now))
        assertNull(p.lastTradeAtMs(null,now))
    }
    @Test fun validBookOnly() {
        assertEquals(101.0,p.validOffer(100.0,101.0))
        assertNull(p.validOffer(101.0,100.0))
        assertNull(p.validOffer(null,100.0))
        assertNull(p.validOffer(100.0,Double.NaN))
    }
    @Test fun independentBreadthIncludesLosersAndMissing() {
        val b=p.breadth(mapOf("A" to 100.0,"B" to 100.0,"C" to 100.0),
            mapOf("A" to 101.0,"B" to 98.0,"C" to 100.0,"UNKNOWN" to 99.0))
        assertEquals(3,b.matched); assertEquals(1,b.advancing)
        assertEquals(1,b.declining); assertEquals(1,b.unchanged)
        assertEquals(0.0,b.medianPct)
    }
    @Test fun remindersContinueWhileUnresolved() {
        assertTrue(p.reminderDue(0L,now))
        assertFalse(p.reminderDue(now-599999L,now))
        assertTrue(p.reminderDue(now-600000L,now))
    }
}
