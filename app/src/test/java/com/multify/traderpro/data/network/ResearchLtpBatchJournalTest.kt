package com.multify.traderpro.data.network
import org.junit.Test
import org.junit.Assert.*
class ResearchLtpBatchJournalTest {
    @Test fun successfulPayloadOnlyIncludesRequestedValidPrices(){
        val bytes="""{"status":"SUCCESS","payload":{"NSE_ABC":101.5,"NSE_BAD":-5,"NSE_OTHER":42}}""".toByteArray()
        assertEquals(mapOf("ABC" to 101.5),ResearchLtpBatchJournal.decode(bytes,setOf("ABC","BAD")))
        assertTrue(ResearchLtpBatchJournal.decode("""{"status":"FAILURE","payload":{"NSE_ABC":101.5}}""".toByteArray(),setOf("ABC")).isEmpty())
    }
    @Test fun prePublicationRequestRejected(){
        assertFalse(com.multify.traderpro.engine.PublicationOutcomeEvidencePolicy.acceptsLive(10000L,9900L,12000L))
        assertTrue(com.multify.traderpro.engine.PublicationOutcomeEvidencePolicy.acceptsLive(10000L,11001L,12000L))
    }
}
