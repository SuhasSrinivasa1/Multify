package com.multify.traderpro.data.repository
import org.junit.Test
import org.junit.Assert.*
class NewsStructuredFilingTest {
    private val index=ForecastNewsSymbolResolutionPolicy.Index(mapOf("ALPHA INDUSTRIES LIMITED" to "ALPHA","BETA EQUIPMENT LIMITED" to "BETA"))
    @Test fun explicitTickerAndConflict(){
        assertEquals("ALPHA",index.resolveFiling("ALPHA - Alpha Industries Limited - Results",false))
        assertEquals("",index.resolveFiling("ALPHA - Beta Equipment Limited - Results",false))
        assertEquals("",index.resolveFiling("UNKNOWN - results",false))
    }
    @Test fun exchangeCodeIsNotGuessedNseSymbol(){
        assertEquals("BSE:539227",index.resolveFiling("Loyal Equipments Ltd -539227- Results",true))
        assertEquals("BSE:539227",index.resolveFiling("539227 - Loyal Equipments Ltd - Results",true))
        assertEquals("",index.resolveFiling("Results in 539227 shares",true))
        assertEquals("BETA",index.resolveFiling("Beta Equipment Limited - 123456 - Results",true))
    }
}
