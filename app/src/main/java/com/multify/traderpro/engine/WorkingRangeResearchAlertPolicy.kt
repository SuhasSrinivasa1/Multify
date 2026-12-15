package com.multify.traderpro.engine

/** Presentation only. A technical confirmation is not a verified executable BUY. */
object WorkingRangeResearchAlertPolicy {
    fun reason(now:Long,confirmed:Long,observed:Long,state:String,orderState:String,
        marketability:String,quoteAgeAtObservation:Long?,entry:Double,target:Double,
        stopPct:Double,firstPrice:Double,lastPrice:Double,offer:Double?,spreadBps:Double?):String? {
        if(state!="IN_RANGE"||orderState!="NOT_ATTEMPTED")return "NOT_ACTIVE_UNCONSUMED"
        if(confirmed<=0||observed<confirmed||now<observed||
            now-confirmed>WorkingRangeEntryMomentumPolicy.MAX_CONFIRMATION_AGE_MS)return "STALE_CONFIRMATION"
        if(marketability!="SELL_OFFER_OBSERVED_NOT_FILL_GUARANTEE"||
            quoteAgeAtObservation==null||quoteAgeAtObservation !in 0L..FixedQuoteMarketabilityPresentationPolicy.CLIENT_RECEIPT_WINDOW_MS)
            return "BOOK_NOT_VERIFIED_AT_OBSERVATION"
        if(offer==null||!offer.isFinite()||offer<=0||
            spreadBps==null||!spreadBps.isFinite()||spreadBps<=0||spreadBps>35)return "UNKNOWN_OR_WIDE_SPREAD"
        if(!entry.isFinite()||entry<=0||!target.isFinite()||target<=entry||
            !stopPct.isFinite()||stopPct<=0||stopPct>=100||offer>=target||lastPrice>=target)return "INVALID_OR_TARGET_ALREADY_REACHED"
        if(WorkingRangeEntryMomentumPolicy.rejectionReason(entry,lastPrice,confirmed,now)!=null||
            WorkingRangeEntryMomentumPolicy.runupRejectionReason(firstPrice,offer)!=null)
            return "MOMENTUM_OR_EXTENSION_CAUTION"
        return null
    }
}
