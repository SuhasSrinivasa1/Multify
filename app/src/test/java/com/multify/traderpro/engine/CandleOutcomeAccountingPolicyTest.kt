package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class CandleOutcomeAccountingPolicyTest {
    @Test fun smallTargetCanStillBeNetLoss(){
        assertEquals(-.10,CandleOutcomeAccountingPolicy.net(1,100.0,100.2)!!,1e-8)
        assertEquals(.70,CandleOutcomeAccountingPolicy.net(-1,100.0,99.0)!!,1e-8)
        assertNull(CandleOutcomeAccountingPolicy.net(1,0.0,100.0))
    }
    @Test fun missingBarsAreNeverLossesOrNoEntry(){
        val start=ZonedDateTime.parse("2026-12-15T10:00:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
        val end=start+3600000
        assertNull(CandleOutcomeAccountingPolicy.expiry(start,15,0,false,start+1000))
        assertEquals("CENSORED_MISSING_BARS",CandleOutcomeAccountingPolicy.expiry(start,15,0,false,end))
        assertEquals("NO_ENTRY_OBSERVED",CandleOutcomeAccountingPolicy.expiry(start,15,end-900000,false,end))
        assertEquals("CENSORED_HORIZON",CandleOutcomeAccountingPolicy.expiry(start,15,end-900000,true,end))
    }
}
