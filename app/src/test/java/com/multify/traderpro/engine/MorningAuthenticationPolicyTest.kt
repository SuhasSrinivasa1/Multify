package com.multify.traderpro.engine

import java.time.ZonedDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class MorningAuthenticationPolicyTest {
    private val policy=MorningAuthenticationPolicy
    private fun at(day:String,time:String)=ZonedDateTime.parse(day+"T"+time+":00+05:30").withZoneSameInstant(ZoneId.of("Asia/Kolkata"))
    private val now=at("2026-12-16","06:10")
    @Test fun afterExpiryAndBeforeAuctionOnly(){
        assertFalse(policy.inWindow(at("2026-12-16","06:09")))
        assertTrue(policy.inWindow(now))
        assertTrue(policy.inWindow(at("2026-12-16","08:59")))
        assertFalse(policy.inWindow(at("2026-12-16","09:00")))
        assertFalse(policy.inWindow(at("2026-12-19","07:00")))
    }
    @Test fun persistedAttemptPreventsRepeatEvenOnFailure(){
        assertTrue(policy.due(now,null,false,0L))
        assertFalse(policy.due(now,"2026-12-16",false,0L))
        assertTrue(policy.due(at("2026-12-17","06:10"),"2026-12-16",false,0L))
    }
    @Test fun verifiedManualLoginAfterExpirySkipsAuto(){
        assertFalse(policy.due(now,null,true,at("2026-12-16","06:05").toInstant().toEpochMilli()))
        assertTrue(policy.due(now,null,true,at("2026-12-16","05:55").toInstant().toEpochMilli()))
        assertTrue(policy.due(now,null,true,at("2026-12-15","08:00").toInstant().toEpochMilli()))
        assertTrue(policy.due(now,null,false,at("2026-12-16","06:05").toInstant().toEpochMilli()))
    }
}
