package com.multify.traderpro.engine
import org.junit.Test
import org.junit.Assert.*
import java.time.ZonedDateTime
class IntelligencePreviewPolicyTest {
    private val t=ZonedDateTime.parse("2026-12-11T10:00:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
    private val p=IntelligencePreviewPolicy
    private fun sample(m:Int,price:Double)=IntelligencePreviewPolicy.Sample(t+m*60000L-1000,t+m*60000L,price)
    private fun signal(id:String="a",at:Long=t)=IntelligencePreviewPolicy.Signal(id,"X",at,1.116,false)
    @Test fun stopCrossingUsesObservedPrice(){
        val r=p.portfolio(listOf(signal()),mapOf("X" to listOf(sample(1,100.0),sample(2,97.0),sample(3,105.0))))
        assertEquals("STOP_FIRST",r.trades.single().state)
        assertTrue(r.trades.single().net!!< -400)
    }
    @Test fun unresolvedReservesCapital(){
        val r=p.portfolio(listOf(signal(),signal("b",t+120000)),mapOf("X" to listOf(sample(1,100.0),sample(3,100.1))))
        assertEquals(1,r.censored);assertEquals(1,r.skipped);assertNull(r.trades.single().net)
    }
    @Test fun priorHighWaterTrail(){
        val path=mapOf("X" to listOf(sample(1,100.0),sample(2,100.9),sample(3,100.5)))
        assertEquals("TRAIL_EXIT",p.portfolio(listOf(signal()),path).trades.single().state)
        assertEquals("CENSORED",p.portfolio(listOf(signal()),path,useTrail=false).trades.single().state)
    }
    @Test fun breadthUnknownAndBalanced(){assertEquals("UNKNOWN",p.regime(5,0,5));assertEquals("MIXED",p.regime(50,50,100))}
}
