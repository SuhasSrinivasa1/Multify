package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class FixedTimingShadowPolicyTest {
    private val p=FixedTimingShadowPolicy
    @Test fun admissionProtectsOfficialAndManagedWork(){
        assertTrue(p.canSample(100000L,85000L,0,25000L,false,false,false,12,true))
        assertFalse(p.canSample(100000L,85001L,0,25000L,false,false,false,12,true))
        assertFalse(p.canSample(100000L,0L,12,25000L,false,false,false,12,true))
        assertFalse(p.canSample(100000L,0L,0,24999L,false,false,false,12,true))
        assertFalse(p.canSample(100000L,0L,0,25000L,true,false,false,12,true))
        assertFalse(p.canSample(100000L,0L,0,25000L,false,true,false,12,true))
        assertFalse(p.canSample(100000L,0L,0,25000L,false,false,true,12,true))
        assertFalse(p.canSample(100000L,0L,0,25000L,false,false,false,11,true))
        assertFalse(p.canSample(100000L,0L,0,25000L,false,false,false,12,false))
    }
    @Test fun combinationNotHighRsiAlone(){
        assertEquals(5.0,p.extension(110.0,100.0,2.0)!!,1e-9)
        assertNull(p.extension(110.0,100.0,0.0))
        assertEquals("EXTENDED_FADING",p.risk(5.0,75.0,-1.0,-0.1))
        assertEquals("NOT_COMBINED",p.risk(5.0,85.0,1.0,0.1))
        assertEquals("MISSING",p.risk(5.0,75.0,null,-0.1))
    }
    @Test fun candleParityRequiresFullValues(){
        val a=FixedCandle(1000L,10.0,11.0,9.0,10.0,100.0)
        val b=a.copy(ts=2000L)
        assertTrue(p.sameCompleted(listOf(a,b),listOf(a,b)))
        assertFalse(p.sameCompleted(listOf(a,b),listOf(a,b.copy(volume=101.0))))
        assertFalse(p.sameCompleted(listOf(a,b),listOf(b,a)))
        assertFalse(p.sameCompleted(emptyList(),emptyList()))
    }
}
