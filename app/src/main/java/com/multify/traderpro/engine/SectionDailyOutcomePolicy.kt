package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Read-only research results; no authority to place an order or alter any strategy. */
object SectionDailyOutcomePolicy {
    private val india=ZoneId.of("Asia/Kolkata")
    data class Bar(val day:String,val open:Double?,val high:Double?,val low:Double?,val close:Double)
    data class Watch(val section:String,val symbol:String,val capturedAt:Long,val anchorDay:String,
        val mode:String,val reference:Double?=null,val side:Int=1)
    data class Result(val watch:Watch,val day:String?,val pct:Double?,val state:String)
    fun day(at:Long?):String? = at?.takeIf{it>0L}?.let{Instant.ofEpochMilli(it).atZone(india).toLocalDate().toString()}
    fun positive(v:Double?):Boolean = v!=null && v.isFinite() && v>0.0
    fun move(from:Double?,to:Double?):Double? =
        if(positive(from)&&positive(to)) (100*(to!!/from!!-1)).takeIf{it.isFinite()} else null
    fun pnlClass(from:Double?,to:Double?):String = when(val m=move(from,to)){
        null->"UNKNOWN"
        else->when {m>0.000001->"PROFIT";m< -0.000001->"LOSS";else->"FLAT"}
    }
    fun sessionMove(bar:Bar?):Double? = bar?.let{move(it.open,it.close)}
    fun signalDay(at:Long?):String? = at?.takeIf{it>0L}?.let {
        val z=Instant.ofEpochMilli(it).atZone(india)
        if(NseEquitySessionCalendar.isOpen(z)) z.toLocalDate().toString() else null
    }
    fun referenceMove(bar:Bar?,reference:Double?,at:Long?,notBefore:Long?=null):Double? {
        if(bar==null||signalDay(at)!=bar.day||at==null||(notBefore!=null&&at<notBefore))return null
        return move(reference,bar.close)
    }
    fun forwardHorizon(mode:String):Int? = mode.removePrefix("SWING_OBSERVED_").toIntOrNull()
        ?.takeIf{mode.startsWith("SWING_OBSERVED_")&&it in setOf(3,5,10,20)}
    fun resolve(w:Watch,bars:List<Bar>,sessions:List<String>):Result {
        val byDay=bars.associateBy{it.day}
        val days=sessions.distinct().sorted()
        fun pending()=Result(w,null,null,"WAIT")
        if(w.mode=="SIGNAL_CLOSE"){
            val bar=byDay[w.anchorDay]?:return pending()
            val pct=referenceMove(bar,w.reference,w.capturedAt)?:return pending()
            return Result(w,bar.day,pct,"COMPLETE")
        }
        // Do not treat a missing calendar/price row as a loss or jump to a later bar.
        val next=days.filter{it>w.anchorDay}
        if(next.isEmpty())return pending()
        val gap=runCatching{java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(w.anchorDay),LocalDate.parse(next.first()))}.getOrDefault(99L)
        if(gap !in 1L..7L)return pending()
        val horizon=forwardHorizon(w.mode)
        if(horizon!=null){
            if(signalDay(w.capturedAt)!=w.anchorDay||!positive(w.reference)||next.size<horizon)return pending()
            // Do not silently skip a missing symbol day within the fixed horizon.
            if(next.take(horizon).any{!positive(byDay[it]?.close)})return pending()
            val day=next[horizon-1]
            val pct=move(w.reference,byDay[day]?.close)?:return pending()
            return Result(w,day,pct,"COMPLETE")
        }
        if(w.mode=="SWING_TOUCH"){
            if(!positive(w.reference))return pending()
            for(d in next.take(3)){
                val bar=byDay[d]?:return pending()
                val low=bar.low ?: return pending()
                val high=bar.high ?: return pending()
                val ref=w.reference ?: return pending()
                if(!positive(low)||!positive(high)||low>high)return pending()
                if(ref in low..high)return Result(w,d,null,"REACHED")
                if(high<ref)return Result(w,d,null,"GAPPED_BELOW_REVIEW")
            }
            return if(next.size>=3)Result(w,next[2],null,"WINDOW_COMPLETE_NOT_REACHED") else pending()
        }
        val bar=byDay[next.first()]?:return pending()
        val pct=sessionMove(bar)?:return pending()
        return Result(w,bar.day,pct,"COMPLETE")
    }
}
