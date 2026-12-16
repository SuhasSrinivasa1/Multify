package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/**
 * Independent Working Range discovery experiment. Only shared market data and
 * completed 5m cache are inputs. Never supplies executable candidates.
 * Feature definitions mirror the existing Range input formulas, but historical
 * coverage and data provenance differ; do not pool results with the baseline.
 */
internal object IndependentRangeShadowPolicy {
    const val VERSION = "range-independent-cache-v1"
    const val MAX_CANDIDATES = 8
    private val india = ZoneId.of("Asia/Kolkata")
    data class Candidate(val symbol:String,val price:Double,val movePct:Double)
    data class Observation(val candidate:Candidate,val bars:Int,val reason:String,
        val decision:WorkingRangeCandidatePolicy.Decision? = null)
    fun rank(prices:Map<String,Double>,opens:Map<String,Double>,universe:Set<String>):List<Candidate> =
        prices.mapNotNull{(symbol,price)->
            val open=opens[symbol]?:return@mapNotNull null
            if(symbol !in universe || !price.isFinite() || !open.isFinite() ||
                price<=0 || open<=0 || !RecommendationPriceBandPolicy.eligible(price))return@mapNotNull null
            Candidate(symbol,price,(price/open-1)*100)
        }.filter{it.movePct>0}.sortedWith(compareByDescending<Candidate>{it.movePct}.thenBy{it.symbol})
    fun evaluate(c:Candidate,raw:List<FixedCandle>,asOf:Long):Observation {
        return evaluateCompleted(c,CandleResearchPolicy.aggregate5mTo15m(raw,asOf),asOf)
    }
    fun evaluateCompleted(c:Candidate,raw15:List<FixedCandle>,asOf:Long):Observation {
        val at=Instant.ofEpochMilli(asOf).atZone(india)
        if(!NseEquitySessionCalendar.isOpen(at))return Observation(c,0,"OUTSIDE_SESSION")
        val bars=raw15.filter{it.ts>0&&it.ts+900_000L<=asOf}.distinctBy{it.ts}.sortedBy{it.ts}
        val session=CandleResearchPolicy.sessionBars(bars,15,asOf)
        // Require latest completed current-session bar and a warmed EMA50.
        if(session.isEmpty()||asOf-(session.last().ts+900_000L) !in 0L until 900_000L)
            return Observation(c,bars.size,"STALE_OR_MISSING_COMPLETED_15M")
        if(bars.size<50)return Observation(c,bars.size,"INSUFFICIENT_HISTORY")
        val closes=bars.map{it.close}
        val vols=bars.map{it.volume}
        fun ema(values:List<Double>,period:Int):Double {
            val alpha=2.0/(period+1)
            return values.drop(1).fold(values.first()){e,v->alpha*v+(1-alpha)*e}
        }
        fun macd(values:List<Double>):Double {
            var fast=values.first();var slow=fast;var signal=0.0;var diff=0.0
            for(i in values.indices){
                if(i>0){fast+=(values[i]-fast)*2/13;slow+=(values[i]-slow)*2/27}
                diff=fast-slow
                if(i==25)signal=diff else if(i>25)signal+=(diff-signal)*2/10
            }
            return diff-signal
        }
        val atr=bars.zipWithNext().takeLast(14).map{(p,b)->
            maxOf(b.high-b.low,abs(b.high-p.close),abs(b.low-p.close))}.average()
        val changes=closes.takeLast(15).zipWithNext().map{(p,v)->v-p}
        val gains=changes.filter{it>0}.sum();val losses=-changes.filter{it<0}.sum()
        // A completely flat sample is not evidence of strong RSI.
        val rsi=if(gains==0.0&&losses==0.0)null else if(losses==0.0)100.0 else 100-100/(1+gains/losses)
        val volumeBase=vols.dropLast(1).takeLast(20).average()
        val recentBase=vols.dropLast(1).takeLast(3).average()
        val recent=bars.takeLast(10)
        val recentVolume=recent.sumOf{it.volume}
        val sessionVolume=session.sumOf{it.volume}
        val e9=ema(closes,9);val e20=ema(closes,20)
        val minutes=java.time.Duration.between(at.toLocalTime(),LocalTime.of(15,30)).toMillis()/60_000.0
        val input=WorkingRangeCandidatePolicy.Inputs(c.price,atr,rsi,
            if(volumeBase>0)vols.last()/volumeBase else null,
            if(recentBase>0)vols.last()/recentBase-1 else null,
            if(recentVolume>0)recent.filter{it.close>=it.open}.sumOf{it.volume}/recentVolume else null,
            e9,e20,ema(closes,50),
            if(atr>0)(e9-ema(closes.dropLast(1),9))/atr else null,
            if(atr>0)(e20-ema(closes.dropLast(1),20))/atr else null,
            if(atr>0)(macd(closes)-macd(closes.dropLast(1)))/atr else null,
            if(sessionVolume>0)session.sumOf{(it.high+it.low+it.close)/3*it.volume}/sessionVolume else null,
            null,null,null,minutes)
        val decision=WorkingRangeCandidatePolicy.assess(input)
        return Observation(c,bars.size,if(decision.matches)"QUALIFIED_SHADOW_ONLY" else "REJECTED",decision)
    }
}
