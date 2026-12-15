package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CandleHistoryPolicyTest {
    private val zone=CandleResearchPolicy.india
    private val day=LocalDate.of(2026,12,15)
    private fun at(d:LocalDate,i:Int)=d.atTime(9,15).atZone(zone).toInstant().toEpochMilli()+i*300_000L
    private fun bar(d:LocalDate,i:Int,c:Double=100.0)=FixedCandle(at(d,i),c,c+1,c-1,c,100.0)
    @Test fun mergeRejectsIncompleteAndConflictingNewBarsAndReusesUnchangedHistory(){
        val old=listOf(bar(day,0),bar(day,1),bar(day,2))
        val fresh=listOf(bar(day,1,101.0),bar(day,2,102.0),bar(day,2,103.0),bar(day,3))
        val merged=CandleHistoryPolicy.merge(old,fresh,at(day,3))
        assertEquals(listOf(at(day,0),at(day,1)),merged.map{it.ts})
        assertEquals(101.0,merged.last().close,0.0)
        assertEquals(merged,CandleHistoryPolicy.merge(merged,emptyList(),at(day,3)))
    }
    @Test fun onlyFullPriorSessionsCountAndCurrentBarIsExcluded(){
        val dates=(1..12).map{day.minusDays(it.toLong())}.sorted()
        val old=dates.flatMapIndexed{j,d->(0..74).map{bar(d,it,100.0+j)}}
        val current=listOf(bar(day,0,120.0),bar(day,1,150.0))
        val context=CandleHistoryPolicy.context(old+current,5,at(day,1))
        assertEquals(12,context.completeSessions)
        assertEquals((111.0/106.0-1)*100,context.return5Pct!!,1e-8)
        assertEquals((111.0/101.0-1)*100,context.return10Pct!!,1e-8)
        assertNull(context.return20Pct)
        assertEquals((121.0-120.0)/121.0*100,context.dayHighDistancePct!!,1e-8)
        assertNotNull(context.rsi14)
        assertNotNull(context.macdHistogram)
        val gap=old.filter{it.ts!=at(dates.first(),25)}
        assertEquals(11,CandleHistoryPolicy.context(gap+current,5,at(day,1)).completeSessions)
    }
    @Test fun warmedCacheRequestsIncrementalWindowInsteadOfFullReload(){
        val history=(1..12).map{day.minusDays(it.toLong())}.sorted().flatMap{d->(0..74).map{bar(d,it)}}
        assertEquals(day.minusDays(28),CandleHistoryPolicy.startDate(emptyList(),day))
        val start=CandleHistoryPolicy.startDate(history,day)
        assertEquals(day.minusDays(1),start)
        // Same requested end: 1 vs 7 calendar-day lookback spans; synthetic workload proxy only.
        assertTrue(java.time.temporal.ChronoUnit.DAYS.between(start,day)<7)
        assertEquals(day.minusDays(28),CandleHistoryPolicy.startDate(history,day.plusDays(6)).minusDays(6))
    }
    @Test fun nightPacingIsExplicitAndBounded(){
        assertEquals(60,CandleHistoryPolicy.NIGHTLY_ATTEMPTS)
        assertEquals(120000L,CandleHistoryPolicy.NIGHTLY_SPACING_MS)
    }
}
