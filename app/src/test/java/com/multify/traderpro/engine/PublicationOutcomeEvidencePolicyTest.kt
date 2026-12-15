package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class PublicationOutcomeEvidencePolicyTest{
    @Test fun rejectsPrePublicationSample(){
        val pub=1797308574892L
        assertFalse(PublicationOutcomeEvidencePolicy.acceptsLive(pub,1797308540000L,1797308540558L))
        assertFalse(PublicationOutcomeEvidencePolicy.acceptsBroadProxy(pub,1797308318018L,1797308540558L))
        assertFalse(PublicationOutcomeEvidencePolicy.acceptsLive(null,pub+5000,pub+6000))
        assertTrue(PublicationOutcomeEvidencePolicy.acceptsLive(pub,pub+2000,pub+3000))
    }
    @Test fun receiptAfterPublicationIsNotEnough(){
        assertFalse(PublicationOutcomeEvidencePolicy.acceptsLive(10000L,9000L,12000L))
        assertFalse(PublicationOutcomeEvidencePolicy.acceptsLive(10000L,10500L,12000L))
        assertNull(PublicationOutcomeEvidencePolicy.anchor(10000L,9000L))
    }
    @Test fun maturityRequiresActualPublicationAndExcludesEarlierPrice(){
        val pub=1797308574892L
        val rows=listOf(FixedSampledRecommendation("A","SYNTHETIC",pub-256000,680.0,1.1161,pub))
        val report=FixedSampledOutcomeResearchPolicy.report(rows,mapOf("A" to listOf(
            FixedSampledQuote(pub-34000,687.95),FixedSampledQuote(pub+60000,683.0),
            FixedSampledQuote(pub+14*60000,681.0))),pub+3600000,true)
        val horizons=report["horizons"] as List<*>
        val all=(horizons.first() as Map<*,*>)["all"] as Map<*,*>
        assertEquals(0,all["full_target_hits"])
        assertEquals(0,all["at_least_0_50_pct"])
        assertEquals(1,all["sampled_events"])
    }
}
