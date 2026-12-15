package com.multify.traderpro.engine

import org.junit.Assert.*
import org.junit.Test

class PortfolioResearchV2Test {
    private val p=PortfolioShadowPolicy
    private fun sampled(s:PortfolioShadowPolicy.State,price:Double,at:Long)=p.observe(s,100,100.0,price,at)
    @Test fun paperDownStagesDoNotRepeatAndReanchorProfit() {
        val s=sampled(p.initial(100.0,100),89.0,1)
        val c=PortfolioShadowPolicy.Candidate("DOWN_RESEARCH","test",10,90.0)
        val a=p.paperAdd(s,c,89.0,1,1000.0)
        assertEquals(110,a.paperRemaining)
        assertEquals((10000+890)/110.0,a.paperAverage,1e-9)
        assertEquals(1,a.downStage)
        assertEquals(80.0,p.nextDown(a)!!,1e-9)
        assertEquals(a,p.paperAdd(a,c,89.0,1,1000.0))
        val b=sampled(a,69.0,2)
        val d=p.paperAdd(b,PortfolioShadowPolicy.Candidate("DOWN_RESEARCH","test",10,80.0),69.0,2,1000.0)
        assertEquals(3,d.downStage)
        assertNull(p.nextDown(d))
        assertEquals(120,d.paperRemaining)
    }
    @Test fun capAndUpStages(){
        val s=sampled(p.initial(100.0,100),116.0,1)
        // The observed price already triggered a profit milestone; never add on that same sample.
        val c=PortfolioShadowPolicy.Candidate("UP_RESEARCH","test",10,105.0)
        assertEquals(s,p.paperAdd(s,c,116.0,1,1000.0))
        val b=sampled(s,116.0,2)
        assertEquals(b,p.paperAdd(b,c,116.0,2,0.0))
        val a=p.paperAdd(b,c,116.0,2,120.0)
        assertEquals(3,a.upStage)
        assertNull(p.nextUp(a))
        assertEquals(b.paperRemaining+1,a.paperRemaining)
        assertTrue(a.addedCost<=120.0)
    }
    @Test fun terminalProtectionClosesPaperResidualOnly(){
        val a=sampled(p.initial(100.0,100),140.0,1)
        val b=sampled(a,129.0,2)
        assertEquals(0,b.paperRemaining)
        assertEquals(100,b.brokerQuantity)
        assertEquals(3,b.stages)
        assertNull(p.nextProtection(b))
        assertEquals(a.peak,b.peak,0.0)
        assertEquals(b,sampled(b,129.0,2))
    }
    @Test fun noAddsAfterProtectionOrExternalChange(){
        val a=sampled(p.initial(100.0,100),121.0,1)
        val c=PortfolioShadowPolicy.Candidate("UP_RESEARCH","test",10,105.0)
        assertEquals(a,p.paperAdd(a,c,121.0,1,2000.0))
        val changed=p.observe(a,99,100.0,122.0,2)
        assertTrue(changed.changed)
        assertEquals(changed,p.paperAdd(changed,c,122.0,2,2000.0))
    }
}
