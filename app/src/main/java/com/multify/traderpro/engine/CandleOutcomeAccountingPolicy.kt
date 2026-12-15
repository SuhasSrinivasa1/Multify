package com.multify.traderpro.engine

/** Completed-bar research accounting; target touch does not imply net profit. */
object CandleOutcomeAccountingPolicy {
    fun net(side:Int,entry:Double,exit:Double,costPct:Double=.30):Double? =
        if(side in setOf(-1,1)&&entry.isFinite()&&entry>0&&exit.isFinite()&&exit>0&&costPct.isFinite()&&costPct>=0)
            side*(exit/entry-1)*100-costPct else null

    fun expiry(detectedAtMs:Long,minutes:Int,lastBarAtMs:Long,entered:Boolean,now:Long):String? {
        if(minutes !in setOf(1,3,5,15)||detectedAtMs<=0)return "CENSORED_INVALID_INTERVAL"
        val day=java.time.Instant.ofEpochMilli(detectedAtMs).atZone(CandleResearchPolicy.india).toLocalDate()
        val close=day.atTime(15,30).atZone(CandleResearchPolicy.india).toInstant().toEpochMilli()
        val horizon=detectedAtMs+60*60_000L
        val end=minOf(close,horizon)
        if(now<end)return null
        val step=minutes*60_000L
        val first=((detectedAtMs+step-1)/step)*step
        val lastExpected=(end/step-1)*step
        return when {
            end<horizon ->"CENSORED_SESSION_END"
            lastExpected<first||lastBarAtMs<lastExpected ->"CENSORED_MISSING_BARS"
            !entered ->"NO_ENTRY_OBSERVED"
            else ->"CENSORED_HORIZON"
        }
    }
}
