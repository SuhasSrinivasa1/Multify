package com.multify.traderpro.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactTradePricesTest {
    @Test fun missingPricesAreNotFabricated() {
        assertEquals("—", displayTradePrice(null))
        assertEquals("—", displayTradePrice(0.0))
        assertEquals("—", displayTradePrice(Double.NaN))
        assertEquals("—", displayTradePrice(-1.0))
        assertEquals("₹372.56", displayTradePrice(372.56))
    }
}
