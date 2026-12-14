package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class CandleResearchPolicyTest {
    private val start=ZonedDateTime.parse("2026-12-15T09:15:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
    private fun bar(i:Int,o:Double,h:Double,l:Double,c:Double)=FixedCandle(start+i*300000L,o,h,l,c,100.0)
    @Test fun catalogHasFiftyDistinctDirectionalNames(){
        val names=CandleResearchPolicy.catalog.flatMap{listOf(it.bull,it.bear)}
        assertEquals(50,names.size);assertEquals(50,names.toSet().size)
    }
    @Test fun completedOnlyAndMissingBarsRejected(){
        val rows=(0..4).map{bar(it,100.0,102.0,99.0,101.0)}
        assertEquals(4,CandleResearchPolicy.sessionBars(rows,5,start+1499999).size)
        assertTrue(CandleResearchPolicy.detect(rows.filterIndexed{i,_->i!=2},5,start+1500000,2.0,101.0).isEmpty())
    }
    @Test fun earlyTwoBarSetupDoesNotWaitForFiveBars(){
        val rows=listOf(bar(0,100.0,101.0,98.0,99.0),bar(1,98.5,102.0,98.0,101.5))
        val found=CandleResearchPolicy.detect(rows,5,start+600000,2.0,101.5)
        assertTrue(found.any{it.pattern=="Bullish engulfing"})
        assertTrue(found.none{it.pattern=="Rising three methods"||it.pattern=="Three white soldiers"})
    }
    @Test fun detectsBullishEngulfingWithProspectiveTrigger(){
        val rows=listOf(bar(0,103.0,104.0,101.0,102.0),bar(1,102.0,103.0,100.0,101.0),
            bar(2,101.0,102.0,99.0,100.0),bar(3,100.0,101.0,98.0,99.0),bar(4,98.5,102.0,98.0,101.5))
        val m=CandleResearchPolicy.detect(rows,5,start+1500000,2.0,101.5).first{it.pattern=="Bullish engulfing"}
        assertTrue(m.entry>101.5&&m.stop<m.entry&&m.target>m.entry)
        assertEquals(100.0,m.bodyPct+m.upperWickPct+m.lowerWickPct,1e-8)
        assertTrue(CandleResearchPolicy.detect(rows,5,start+1500000,2.0,105.0).none{it.pattern=="Bullish engulfing"})
    }
}
