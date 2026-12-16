package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class RangeTimingResearchPolicyTest {
    @Test fun extensionOrFadingAfterRunup(){
        assertTrue(RangeTimingResearchPolicy.extended(4.1,0.0,1.0))
        assertTrue(RangeTimingResearchPolicy.extended(1.0,0.5,-0.01))
        assertFalse(RangeTimingResearchPolicy.extended(4.0,0.49,-1.0))
        assertFalse(RangeTimingResearchPolicy.extended(null,null,null))
        assertFalse(RangeTimingResearchPolicy.extended(Double.NaN,0.5,null))
        assertFalse(RangeTimingResearchPolicy.extended(1.0,0.8,0.1))
    }
}
