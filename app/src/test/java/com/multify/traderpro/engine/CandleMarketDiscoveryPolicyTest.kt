package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test

class CandleMarketDiscoveryPolicyTest {
    @Test fun ranksFullUniverseMoversBothDirectionsWithoutFixedInputs(){
        val current=mapOf("UP" to 110.0,"DOWN" to 90.0,"FLAT" to 100.0,"NOT_LISTED" to 200.0)
        val previous=mapOf("UP" to 108.0,"DOWN" to 92.0,"FLAT" to 100.0,"NOT_LISTED" to 100.0)
        val baseline=mapOf("UP" to 100.0,"DOWN" to 100.0,"FLAT" to 100.0,"NOT_LISTED" to 100.0)
        val result=CandleMarketDiscoveryPolicy.rank(current,previous,baseline,setOf("UP","DOWN","FLAT"))
        assertEquals(3,result.quotedCount)
        assertTrue(result.candidates.any{it.symbol=="UP"&&it.direction=="UP"})
        assertTrue(result.candidates.any{it.symbol=="DOWN"&&it.direction=="DOWN"})
        assertFalse(result.candidates.any{it.symbol=="NOT_LISTED"})
        assertEquals(100.0/3.0,result.marketBreadthPct!!,1e-8)
    }
    @Test fun candidateSelectionIsIndependentOfFixedRecommendationCollections(){
        val current=mapOf("AAA" to 105.0,"BBB" to 95.0)
        val previous=mapOf("AAA" to 100.0,"BBB" to 100.0)
        val baseline=mapOf("AAA" to 100.0,"BBB" to 100.0)
        val first=CandleMarketDiscoveryPolicy.rank(current,previous,baseline,setOf("AAA","BBB"))
        val second=CandleMarketDiscoveryPolicy.rank(current,previous,baseline,setOf("AAA","BBB"))
        assertEquals(first,second)
        assertEquals(setOf("AAA","BBB"),first.candidates.map{it.symbol}.toSet())
    }
}
