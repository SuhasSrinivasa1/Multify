package com.multify.traderpro.engine

/** Planning telemetry only, never authority to send a broker request. */
object SingleApiCapacityPolicy {
    data class Plan(val batches:Int,val candidates:Int,val intervalMs:Long,
        val livePerMinute:Double,val historyPerMinute:Double,val fitsNominalBudget:Boolean)
    fun plan(symbols:Int,candidates:Int,intervalMs:Long):Plan {
        require(symbols>=0&&candidates>=0&&intervalMs>0)
        val batches=(symbols.toLong()+49L)/50L
        val live=(batches+candidates)*60_000.0/intervalMs
        val history=candidates*60_000.0/intervalMs
        val allowance=MarketDataPriorityAdmissionPolicy.allowedLiveTraffic(false,false)
        return Plan(batches.toInt(),candidates,intervalMs,live,history,
            live<=allowance.perMinute&&history<=com.multify.traderpro.data.network.GrowwHistoricalThrottlePolicy.APP_PER_MINUTE)
    }
    // Never pass a Beta/stale token to the Alpha compatibility route.
    fun alphaTokenMatches(requestToken:String,alphaToken:String?):Boolean =
        !alphaToken.isNullOrBlank()&&requestToken==alphaToken
}
