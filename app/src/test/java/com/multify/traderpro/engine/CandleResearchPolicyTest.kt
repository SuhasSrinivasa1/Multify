package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class CandleResearchPolicyTest {
    private val start=ZonedDateTime.parse("2026-12-15T09:15:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
    private fun bar(i:Int,o:Double,h:Double,l:Double,c:Double,volume:Double=100.0)=
        FixedCandle(start+i*300000L,o,h,l,c,volume)
    @Test fun catalogHasSeventyFourDistinctDirectionalNames(){
        val names=CandleResearchPolicy.catalog.flatMap{listOf(it.bull,it.bear)}
        assertEquals(74,names.size);assertEquals(74,names.toSet().size)
    }
    @Test fun completedOnlyAndMissingBarsRejected(){
        val rows=(0..4).map{bar(it,100.0,102.0,99.0,101.0)}
        assertEquals(4,CandleResearchPolicy.sessionBars(rows,5,start+1499999).size)
        assertTrue(CandleResearchPolicy.detect(rows.filterIndexed{i,_->i!=2},5,start+1500000,2.0,101.0).isEmpty())
    }
    @Test fun twoBarPatternNeedsPriorTrendButNotFivePatternBars(){
        val prior=(0..5).map{bar(it,110.0-it,111.0-it,108.0-it,109.0-it)}
        val pattern=listOf(bar(6,104.0,105.0,101.0,102.0),bar(7,101.5,106.0,101.0,105.5))
        val found=CandleResearchPolicy.detect(prior+pattern,5,start+8*300000L,2.0,105.5)
        assertTrue(found.any{it.pattern=="Bullish engulfing"})
        assertTrue(found.none{it.pattern=="Rising three methods"||it.pattern=="Three white soldiers"})
    }
    @Test fun detectsBullishEngulfingWithProspectiveTriggerAndStructuralStop(){
        val prior=(0..9).map{bar(it,112.0-it,113.0-it,110.0-it,111.0-it)}
        val pattern=listOf(bar(10,102.0,103.0,99.0,100.0),bar(11,99.5,104.0,99.0,103.5))
        val rows=prior+pattern
        val m=CandleResearchPolicy.detect(rows,5,start+12*300000L,2.0,103.5).first{it.pattern=="Bullish engulfing"}
        assertTrue(m.entry>103.5&&m.stop<99.0&&m.target>m.entry)
        assertEquals(100.0,m.bodyPct+m.upperWickPct+m.lowerWickPct,1e-8)
        assertTrue(CandleResearchPolicy.detect(rows,5,start+12*300000L,2.0,110.0).none{it.pattern=="Bullish engulfing"})
    }
    @Test fun flatTrendDoesNotCreateBullishHarami(){
        val flat=(0..9).map{bar(it,100.0,101.0,99.0,100.0)}
        val pattern=listOf(bar(10,102.0,103.0,98.0,99.0),bar(11,100.0,101.0,99.0,100.5))
        val found=CandleResearchPolicy.detect(flat+pattern,5,start+12*300000L,2.0,100.5)
        assertFalse(found.any{it.pattern=="Bullish harami"})
    }
    @Test fun fiveMinuteBarsAggregateOnlyIntoCompleteFifteenMinuteBars(){
        val rows=(0..5).map{bar(it,100.0+it,102.0+it,99.0+it,101.0+it,10.0)}
        val aggregated=CandleResearchPolicy.aggregate5mTo15m(rows,start+6*300000L)
        assertEquals(2,aggregated.size)
        assertEquals(100.0,aggregated.first().open,0.0)
        assertEquals(103.0,aggregated.first().close,0.0)
        assertEquals(30.0,aggregated.first().volume,0.0)
        assertEquals(1,CandleResearchPolicy.aggregate5mTo15m(rows.dropLast(1),start+6*300000L).size)
    }
}
