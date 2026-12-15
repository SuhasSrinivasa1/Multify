package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** One scheduled attempt per account and IST session day. Manual recovery stays available. */
internal object MorningAuthenticationPolicy {
    private val india=ZoneId.of("Asia/Kolkata")
    private val start=LocalTime.of(6,10)
    private val end=LocalTime.of(9,0)
    fun day(now:ZonedDateTime)=now.withZoneSameInstant(india).toLocalDate().toString()
    fun inWindow(now:ZonedDateTime):Boolean {
        val at=now.withZoneSameInstant(india)
        return at.dayOfWeek.value in 1..5 && at.toLocalTime()>=start && at.toLocalTime()<end
    }
    fun currentMorning(now:ZonedDateTime,authenticatedAtMs:Long):Boolean {
        if(authenticatedAtMs<=0||authenticatedAtMs>now.toInstant().toEpochMilli())return false
        val at=Instant.ofEpochMilli(authenticatedAtMs).atZone(india)
        return day(at)==day(now)&&at.toLocalTime()>=LocalTime.of(6,0)
    }
    fun due(now:ZonedDateTime,attemptDay:String?,authenticated:Boolean,authenticatedAtMs:Long):Boolean =
        inWindow(now)&&attemptDay!=day(now)&&!(authenticated&&currentMorning(now,authenticatedAtMs))
}
