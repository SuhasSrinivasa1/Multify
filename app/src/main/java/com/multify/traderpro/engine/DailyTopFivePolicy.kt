package com.multify.traderpro.engine

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/** Independent research model. Never an execution, Fixed, Forecast or Range input. */
object DailyTopFivePolicy {
    val india: ZoneId = ZoneId.of("Asia/Kolkata")
    const val VERSION = "daily-top-five-v1"
    const val COST_STRESS_PCT = 0.30
    val baseWeights = linkedMapOf("fixed" to .17, "range" to .13, "equity" to .19,
        "support" to .10, "institutional" to .15, "news" to .20, "context" to .06)
    data class Evidence(val family:String,val value:Double,val detail:String,val atMs:Long)
    data class Candidate(val symbol:String,val reference:Double,val evidence:List<Evidence>)
    data class Pick(val symbol:String,val side:Int,val score:Double,val reference:Double,
        val evidence:List<Evidence>,val contributions:Map<String,Double>)
    data class Result(val open:Double,val close:Double,val directionalPct:Double,
        val netStressPct:Double,val state:String,val evaluatedAtMs:Long)
    data class Learning(val weights:Map<String,Double>,val days:Int,val examples:Int)
    data class Example(val day:String,val symbol:String,val family:String,val signal:Double,val move:Double)
    fun regularSessionDate(date:LocalDate):Boolean =
        date.dayOfWeek!=java.time.DayOfWeek.SATURDAY && date.dayOfWeek!=java.time.DayOfWeek.SUNDAY &&
            date!=LocalDate.of(2026,12,25)
    fun previousRegularSessionDate(day:LocalDate):LocalDate {
        var prior=day.minusDays(1)
        while(!regularSessionDate(prior))prior=prior.minusDays(1)
        return prior
    }
    fun morning(at:ZonedDateTime):Boolean {
        val n=at.withZoneSameInstant(india)
        return NseEquitySessionCalendar.isPreOpenAuctionWindow(n) &&
            n.toLocalTime()>=LocalTime.of(9,0) && n.toLocalTime()<LocalTime.of(9,15) &&
            regularSessionDate(n.toLocalDate())
    }
    fun cutoff(day:LocalDate):Long=day.atTime(9,0).atZone(india).toInstant().toEpochMilli()
    fun rank(rows:List<Candidate>,weights:Map<String,Double>,cutoffMs:Long):List<Pick> {
        val scored=rows.distinctBy{it.symbol}.mapNotNull { row ->
            if(row.symbol.isBlank() || !row.reference.isFinite() || row.reference<=0)return@mapNotNull null
            val evidence=row.evidence.filter{it.family in baseWeights && it.atMs in 1..cutoffMs &&
                it.value.isFinite() && abs(it.value)<=1.0}.distinctBy{it.family}
            val parts=evidence.associate{it.family to it.value*(weights[it.family]?:baseWeights.getValue(it.family))}
            val score=parts.values.sum()
            val side=if(score>0)1 else -1
            val agreeing=evidence.filter{it.value*side>=.15}.map{if(it.family in setOf("fixed","range"))"intraday_setup" else it.family}.distinct()
            if(abs(score)<.12 || agreeing.size<2)return@mapNotNull null
            Pick(row.symbol,side,score,row.reference,evidence,parts)
        }
        val longs=scored.filter{it.side==1}.sortedWith(compareByDescending<Pick>{it.score}.thenBy{it.symbol})
        val shorts=scored.filter{it.side==-1}.sortedWith(compareBy<Pick>{it.score}.thenBy{it.symbol})
        // Reserve three long slots, up to two bearish slots. No low-quality forced entries.
        val mandatory=longs.take(3)
        val remainder=(longs.drop(3)+shorts.take(2)).sortedWith(
            compareByDescending<Pick>{abs(it.score)}.thenBy{it.symbol}).take(2)
        return mandatory+remainder
    }
    fun outcome(pick:Pick,bar:SectionDailyOutcomePolicy.Bar,atMs:Long):Result? {
        val o=bar.open?:return null
        val c=bar.close?:return null
        if(!o.isFinite()||!c.isFinite()||o<=0||c<=0)return null
        val move=pick.side*(c/o-1)*100
        if(!move.isFinite())return null
        return Result(o,c,move,move-COST_STRESS_PCT,
            when {move>0.05->"WIN";move< -0.05->"LOSS";else->"FLAT"},atMs)
    }
    fun learn(rows:List<Example>):Learning {
        val clean=rows.filter{it.family in baseWeights && it.signal.isFinite() &&
            abs(it.signal)>=.15 && it.move.isFinite()}.distinctBy{Triple(it.day,it.symbol,it.family)}
        val days=clean.map{it.day}.distinct().size
        val examples=clean.map{it.day to it.symbol}.distinct().size
        if(days<20 || examples<100)return Learning(baseWeights,days,examples)
        val raw=baseWeights.mapValues{(family,weight)->
            val cohort=clean.filter{it.family==family}
            if(cohort.size<40 || cohort.map{it.day}.distinct().size<10)weight else {
                // Beta(10,10) shrinkage; bounded relative adjustment, no daily overfit.
                val wins=cohort.count{it.signal*it.move>0.0}
                val posterior=(wins+10.0)/(cohort.size+20.0)
                weight*(1.0+(posterior-.5).coerceIn(-.15,.15))
            }
        }
        val sum=raw.values.sum()
        return Learning(raw.mapValues{it.value/sum},days,examples)
    }
}
