package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class WorkingRangeResearchAlertPolicyTest {
    private fun reason(book:String="SELL_OFFER_OBSERVED_NOT_FILL_GUARANTEE",spread:Double?=5.0,
        age:Long=20000,offer:Double?=100.1,state:String="IN_RANGE",order:String="NOT_ATTEMPTED")=
        WorkingRangeResearchAlertPolicy.reason(1000000,1000000-age,1000000-age,state,order,book,500L,
            100.0,101.116,1.0,100.0,100.0,offer,spread)
    @Test fun eligibleResearchWatch(){assertNull(reason())}
    @Test fun blocksTACNoOffer(){assertNotNull(reason(book="UPPER_BAND_NO_SELL_OFFER",offer=null))}
    @Test fun blocksUnknownSpreadAndStale(){assertNotNull(reason(spread=null));assertNotNull(reason(spread=0.0));assertNotNull(reason(age=120001))}
    @Test fun blocksTerminalAndReserved(){assertNotNull(reason(state="STOP_FIRST_SAMPLED"));assertNotNull(reason(order="ORDER_INTENT_RESERVED"))}
}
