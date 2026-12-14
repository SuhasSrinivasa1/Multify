package com.multify.traderpro.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class SwingEntryAlertPolicyTest {
    private val now=1_800_000_000_000L
    private fun decide(price:Double?,lower:Double=480.0,upper:Double=484.8,
        state:String="WATCHING",complete:Boolean=true,age:Long=90_000L)=
        SwingEntryAlertPolicy.decide(complete,now-age,now,price,lower,upper,state)

    @Test fun freshCompletedSweepInsideZoneCreatesOneResearchEvent(){
        assertEquals(SwingEntryAlertPolicy.Decision.ZONE_REACHED,decide(482.4))
    }
    @Test fun priceAboveZoneContinuesWatching(){
        assertEquals(SwingEntryAlertPolicy.Decision.WATCHING,decide(490.0))
    }
    @Test fun belowEma20InvalidatesInsteadOfAlerting(){
        assertEquals(SwingEntryAlertPolicy.Decision.INVALIDATED,decide(479.99))
    }
    @Test fun incompleteOrStaleSweepsNeverAlert(){
        assertEquals(SwingEntryAlertPolicy.Decision.INCOMPLETE_SWEEP,decide(482.0,complete=false))
        assertEquals(SwingEntryAlertPolicy.Decision.STALE_SWEEP,decide(482.0,age=180_001L))
    }
    @Test fun invalidAndMissingQuotesNeverAlert(){
        assertEquals(SwingEntryAlertPolicy.Decision.NO_QUOTE,decide(null))
        assertEquals(SwingEntryAlertPolicy.Decision.INVALID_ZONE,decide(482.0,lower=490.0,upper=480.0))
    }
    @Test fun alertIsNotRepeatedAndInvalidationDoesNotRearm(){
        assertEquals(SwingEntryAlertPolicy.Decision.ALREADY_ALERTED,decide(482.0,state="ALERTED"))
        assertEquals(SwingEntryAlertPolicy.Decision.INVALIDATED,decide(482.0,state="INVALIDATED_BELOW_EMA20"))
        assertEquals(SwingEntryAlertPolicy.Decision.ALREADY_ALERTED,decide(482.0,state="ALERTED_THEN_INVALIDATED"))
    }
}
