package com.multify.traderpro.engine

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class ResearchEntryReferencePolicyTest {
    private val now=Instant.parse("2026-12-09T05:30:00Z").toEpochMilli()
    @Test fun verifiedSourcesAndFreshness() {
        val p=ResearchEntryReferencePolicy
        assertEquals(101.0,p.resolve("ABC",now,true,101.0,now-60_000,100.0,"2026-12-08").price!!,0.0)
        assertEquals(98.0,p.resolve("ABC",now,true,101.0,now-181_000,100.0,"2026-12-08",98.0).price!!,0.0)
        assertNull(p.resolve("ABC",now,true,null,0,100.0,"2026-12-09").price)
        assertNull(p.resolve("BSE:ABC",now,true,101.0,now-1000,100.0,"2026-12-08").price)
        assertNull(p.resolve("ABC",now,false,null,0,100.0,"2026-11-01").price)
        assertEquals(95.0,p.resolve("ABC",now,false,null,0,null,"",eventPrice=95.0,eventAtMs=now-60_000,eventSeenAtMs=now-120_000).price!!,0.0)
        assertNull(p.resolve("ABC",now,false,null,0,null,"",eventPrice=95.0,eventAtMs=now-120_000,eventSeenAtMs=now-60_000).price)
    }
}
