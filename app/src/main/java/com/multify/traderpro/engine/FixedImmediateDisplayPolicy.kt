package com.multify.traderpro.engine

/** Presentation-only snapshot. No order identifiers, no BUY authority, no broker calls. */
internal object FixedImmediateDisplayPolicy {
    const val TTL_MS=180_000L
    data class Row(val day:String,val symbol:String,val scanAtMs:Long,val price:Double,
        val readyAtMs:Long,val confirmed:Boolean=false)
    fun eligible(tier:String,publishEligible:Boolean,executionEligible:Boolean,price:Double?):Boolean =
        tier=="PRIMARY" && publishEligible && executionEligible && price!=null &&
            price.isFinite() && RecommendationPriceBandPolicy.eligible(price)
    fun visible(rows:List<Row>,day:String,nowMs:Long,marketOpen:Boolean,scannerEnabled:Boolean,
                brokerReady:Boolean,alreadyDisplayed:Set<Pair<String,Long>>):List<Row> {
        if(!marketOpen||!scannerEnabled||!brokerReady)return emptyList()
        return rows.filter { it.day==day && nowMs-it.readyAtMs in 0L..TTL_MS &&
            nowMs-it.scanAtMs in 0L..5*60_000L &&
            (it.symbol.uppercase(java.util.Locale.US) to it.scanAtMs) !in alreadyDisplayed }
            .distinctBy{it.symbol.uppercase(java.util.Locale.US)}
            .sortedWith(compareByDescending<Row>{it.confirmed}.thenByDescending{it.readyAtMs})
    }
}
