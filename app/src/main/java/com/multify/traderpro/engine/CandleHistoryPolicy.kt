package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** Completed bars only. No trading authority and no dependence on Fixed features. */
object CandleHistoryPolicy {
    const val LOOKBACK_DAYS=28L
    const val MAX_BARS=2300
    const val NIGHTLY_ATTEMPTS=60
    const val NIGHTLY_SPACING_MS=120_000L
    const val STEP=300_000L
    data class Context(val completeSessions:Int,val return5Pct:Double?,val return10Pct:Double?,
        val return20Pct:Double?,val rsi14:Double?,val rsiSlope:Double?,
        val macdHistogram:Double?,val macdHistogramSlope:Double?,val dayHighDistancePct:Double?,
        val minutesToClose:Int)
    fun merge(old:List<FixedCandle>,fresh:List<FixedCandle>,asOf:Long):List<FixedCandle>{
        val floor=Instant.ofEpochMilli(asOf).atZone(CandleResearchPolicy.india).toLocalDate()
            .minusDays(LOOKBACK_DAYS).atStartOfDay(CandleResearchPolicy.india).toInstant().toEpochMilli()
        // A fresh, unambiguous broker response supersedes a cached bar at the same time.
        // Conflicting duplicates in a single response remove that timestamp, not pick an arbitrary price.
        val validFresh=fresh.filter{CandleResearchPolicy.valid(it)&&it.ts<=asOf-STEP}
        val touched=validFresh.map{it.ts}.toSet()
        return CandleResearchPolicy.historyBars(old.filter{it.ts !in touched}+validFresh,5,asOf)
            .filter{it.ts>=floor}.takeLast(MAX_BARS)
    }
    fun startDate(old:List<FixedCandle>,today:LocalDate):LocalDate{
        val last=old.lastOrNull()?.let{Instant.ofEpochMilli(it.ts).atZone(CandleResearchPolicy.india).toLocalDate()}
        return if(old.size>=75*10 && last!=null && last in today.minusDays(5)..today)
            last else today.minusDays(LOOKBACK_DAYS)
    }
    private fun rsi(values:List<Double>):Double?{
        if(values.size<15)return null
        val changes=values.zipWithNext{a,b->b-a}
        var g=changes.take(14).sumOf{maxOf(it,0.0)}/14
        var l=changes.take(14).sumOf{maxOf(-it,0.0)}/14
        for(d in changes.drop(14)){g=(g*13+maxOf(d,0.0))/14;l=(l*13+maxOf(-d,0.0))/14}
        return if(l==0.0)if(g==0.0)50.0 else 100.0 else 100.0-100.0/(1+g/l)
    }
    private fun ema(v:List<Double>,n:Int):List<Double>{
        if(v.size<n)return emptyList()
        var e=v.take(n).average()
        val out=mutableListOf(e)
        for(x in v.drop(n)){e+=(x-e)*2.0/(n+1);out+=e}
        return out
    }
    private fun histogram(v:List<Double>):List<Double>{
        val slow=ema(v,26);val fast=ema(v,12).takeLast(slow.size)
        val macd=fast.zip(slow){a,b->a-b}
        val signal=ema(macd,9)
        return macd.takeLast(signal.size).zip(signal){a,b->a-b}
    }
    fun context(raw:List<FixedCandle>,minutes:Int,asOf:Long):Context{
        val history=CandleResearchPolicy.historyBars(raw,minutes,asOf)
        val zone=CandleResearchPolicy.india
        val now=Instant.ofEpochMilli(asOf).atZone(zone)
        val day=now.toLocalDate()
        val step=minutes*60_000L
        val count=375/minutes
        val complete=history.groupBy{Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate()}
            .filter{(d,b)->d<day&&b.size==count&&b.first().ts==d.atTime(9,15).atZone(zone).toInstant().toEpochMilli()&&
                b.zipWithNext().all{(a,z)->z.ts-a.ts==step}}
            .toSortedMap().values.map{it.last().close}
        fun ret(n:Int)=if(complete.size>n)(complete.last()/complete[complete.size-1-n]-1)*100 else null
        val closes=history.takeLast(200).map{it.close}
        val r=rsi(closes);val prior=rsi(closes.dropLast(1));val h=histogram(closes)
        val session=history.filter{Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate()==day}
        val high=session.maxOfOrNull{it.high}
        return Context(complete.size,ret(5),ret(10),ret(20),r,
            if(r!=null&&prior!=null)r-prior else null,h.lastOrNull(),
            if(h.size>=2)h.last()-h[h.lastIndex-1] else null,
            if(high!=null&&session.isNotEmpty())(high-session.last().close)/high*100 else null,
            java.time.Duration.between(now.toLocalTime(),LocalTime.of(15,30)).toMinutes().coerceAtLeast(0).toInt())
    }
}
