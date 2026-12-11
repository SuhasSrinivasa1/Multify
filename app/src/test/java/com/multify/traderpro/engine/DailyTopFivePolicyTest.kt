package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class DailyTopFivePolicyTest {
    private val t=1000L
    private fun candidate(symbol:String,side:Int,score:Double=1.0)=DailyTopFivePolicy.Candidate(symbol,100.0,
        listOf("equity","news","institutional").map{DailyTopFivePolicy.Evidence(it,score*side,"observed",t)})
    @Test fun reserveThreeLongsAndAtMostTwoBearish(){
        val rows=(1..6).map{candidate("L"+it,1,.8)}+(1..6).map{candidate("S"+it,-1)}
        val p=DailyTopFivePolicy.rank(rows,DailyTopFivePolicy.baseWeights,t)
        assertEquals(5,p.size);assertEquals(3,p.count{it.side==1});assertEquals(2,p.count{it.side==-1})
        assertEquals(p.size,p.map{it.symbol}.distinct().size)
    }
    @Test fun noForcedLongOrFutureEvidence(){
        val weak=DailyTopFivePolicy.Candidate("WEAK",100.0,listOf(
            DailyTopFivePolicy.Evidence("fixed",1.0,"same source",t),
            DailyTopFivePolicy.Evidence("range",1.0,"same source",t),
            DailyTopFivePolicy.Evidence("news",1.0,"future",t+1)))
        val p=DailyTopFivePolicy.rank(listOf(weak,candidate("S",-1)),DailyTopFivePolicy.baseWeights,t)
        assertEquals(listOf("S"),p.map{it.symbol})
    }
    @Test fun strictMorningWindowInIst(){
        fun at(s:String)=ZonedDateTime.parse(s+"+05:30[Asia/Kolkata]")
        assertFalse(DailyTopFivePolicy.morning(at("2026-12-15T08:59:59")))
        assertTrue(DailyTopFivePolicy.morning(at("2026-12-15T09:00:00")))
        assertTrue(DailyTopFivePolicy.morning(at("2026-12-15T09:14:59")))
        assertFalse(DailyTopFivePolicy.morning(at("2026-12-15T09:15:00")))
        assertFalse(DailyTopFivePolicy.morning(at("2026-12-25T09:00:00")))
        assertFalse(DailyTopFivePolicy.morning(at("2026-12-19T09:00:00")))
    }
    @Test fun directionAndCostsSeparate(){
        val p=DailyTopFivePolicy.rank(listOf(candidate("S",-1)),DailyTopFivePolicy.baseWeights,t).single()
        val result=DailyTopFivePolicy.outcome(p,SectionDailyOutcomePolicy.Bar("2026-12-15",100.0,101.0,98.0,99.0),2000L)!!
        assertEquals("WIN",result.state);assertEquals(1.0,result.directionalPct,1e-8)
        assertEquals(.7,result.netStressPct,1e-8)
        assertNull(DailyTopFivePolicy.outcome(p,SectionDailyOutcomePolicy.Bar("2026-12-15",null,null,null,99.0),2000L))
    }
    @Test fun smallCohortDoesNotTuneWeights(){
        val rows=(1..100).map{DailyTopFivePolicy.Example("2026-12-15","S"+it,"news",1.0,2.0)}
        assertEquals(DailyTopFivePolicy.baseWeights,DailyTopFivePolicy.learn(rows).weights)
    }
}
