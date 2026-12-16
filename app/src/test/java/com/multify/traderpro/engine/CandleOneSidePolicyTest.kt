package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

class CandleOneSidePolicyTest {
    private val p=CandleOneSidePolicy
    private fun candidate(side:Int,up:Boolean,minutes:Int=15,companion:String="UNKNOWN",weak:Boolean=false,
                          pattern:String=if(side==1)"NR4 bullish breakout" else "NR4 bearish breakdown"):CandleOneSidePolicy.Candidate{
        val d=if(up)1.0 else -1.0
        val m=CandleResearchPolicy.Match(pattern,side,100.0,100.0+side*3,100.0-side*2,1000L,
            20.0,40.0,40.0,1.0,98.0,102.0,1.1,"test",2.0,
            trendRegime=if(weak)"MIXED" else if(up)"UPTREND" else "DOWNTREND",
            companionTrend=companion,vwapDistanceAtr=if(weak)0.0 else d,
            qualityScore=4,historicalContext=if(weak)null else CandleHistoryPolicy.Context(10,null,null,null,
                if(up)60.0 else 40.0,d,null,d*.1,1.0,120))
        return CandleOneSidePolicy.Candidate(m,minutes,1000L)
    }
    @Test fun nr4SelectsOnlyEvidenceAlignedSide(){
        assertEquals(1,p.select(listOf(candidate(1,true),candidate(-1,true))).chosen!!.candidate.match.side)
        assertEquals(-1,p.select(listOf(candidate(1,false),candidate(-1,false))).chosen!!.candidate.match.side)
    }
    @Test fun weakOrMissingNeverForcesDirection(){
        assertNull(p.select(listOf(candidate(1,true,weak=true),candidate(-1,false,weak=true))).chosen)
    }
    @Test fun conflictingTimeframesAbstain(){
        val d=p.select(listOf(candidate(1,true,15),candidate(-1,false,5)))
        assertNull(d.chosen);assertEquals("CROSS_TIMEFRAME_OR_PATTERN_CONFLICT",d.reason)
    }
    @Test fun opposingCompanionVetoes(){
        assertNull(p.select(listOf(candidate(1,true,companion="DOWNTREND"))).chosen)
    }
    @Test fun sameSideMultiplePatternsAndTimeframesChooseOneDeterministically(){
        val a=candidate(1,true,5);val b=candidate(1,true,15)
        assertEquals(b,p.select(listOf(a,b)).chosen!!.candidate)
        assertEquals(b,p.select(listOf(b,a)).chosen!!.candidate)
    }
    @Test fun episodeLockIsSymmetricAndAllowsLaterNewEpisode(){
        assertTrue(p.overlaps(1000,1000+p.EPISODE_MS-1))
        assertTrue(p.overlaps(1000+p.EPISODE_MS-1,1000))
        assertFalse(p.overlaps(1000,1000+p.EPISODE_MS))
    }
}
