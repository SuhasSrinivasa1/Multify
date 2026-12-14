package com.multify.traderpro.engine

import kotlin.math.abs
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Explicit symmetric geometric research hypotheses, not TA-Lib numerical parity.
 * No broker dependency, no Fixed scoring or order authority.
 */
object CandleResearchPolicy {
    const val VERSION = "CANDLE_RESEARCH_V1"
    val india: ZoneId = ZoneId.of("Asia/Kolkata")
    data class Match(val pattern: String, val side: Int, val entry: Double, val target: Double,
        val stop: Double, val barAtMs: Long, val bodyPct: Double, val upperWickPct: Double,
        val lowerWickPct: Double, val rangePct: Double, val support: Double?, val resistance: Double?,
        val relativeVolume: Double?, val context: String, val atr: Double)
    data class Spec(val bull: String, val bear: String)
    // 25 directional pairs = 50 individually named, executable research rules.
    val catalog = listOf(
        Spec("Hammer at support","Shooting star at resistance"),
        Spec("Inverted hammer","Hanging man"),
        Spec("Dragonfly doji","Gravestone doji"),
        Spec("Bullish marubozu","Bearish marubozu"),
        Spec("Bullish belt hold","Bearish belt hold"),
        Spec("Bullish engulfing","Bearish engulfing"),
        Spec("Bullish harami","Bearish harami"),
        Spec("Bullish harami cross","Bearish harami cross"),
        Spec("Piercing line","Dark cloud cover"),
        Spec("Tweezer bottom","Tweezer top"),
        Spec("Bullish kicker","Bearish kicker"),
        Spec("Bullish counterattack","Bearish counterattack"),
        Spec("Morning star","Evening star"),
        Spec("Morning doji star","Evening doji star"),
        Spec("Three white soldiers","Three black crows"),
        Spec("Three inside up","Three inside down"),
        Spec("Three outside up","Three outside down"),
        Spec("Rising three methods","Falling three methods"),
        Spec("Bullish inside-bar breakout","Bearish inside-bar breakout"),
        Spec("Bullish outside bar","Bearish outside bar"),
        Spec("Bullish abandoned baby","Bearish abandoned baby"),
        Spec("Bullish tasuki gap","Bearish tasuki gap"),
        Spec("Bullish separating lines","Bearish separating lines"),
        Spec("Bullish three-line strike","Bearish three-line strike"),
        Spec("Bullish long-legged doji breakout","Bearish long-legged doji breakout")
    )
    private data class B(val o: Double,val h: Double,val l: Double,val c: Double) {
        val r get()=h-l
        val body get()=abs(c-o)
        val up get()=h-maxOf(o,c)
        val down get()=minOf(o,c)-l
        val green get()=c>o
        val red get()=c<o
        val doji get()=r>0 && body<=r*.10
        val strong get()=r>0 && body>=r*.60
        val small get()=r>0 && body<=r*.30
        val mid get()=(o+c)/2
        fun inside(p:B)=h<=p.h && l>=p.l
        fun bodyInside(p:B)=maxOf(o,c)<=maxOf(p.o,p.c)&&minOf(o,c)>=minOf(p.o,p.c)
        fun engulfs(p:B)=minOf(o,c)<=minOf(p.o,p.c)&&maxOf(o,c)>=maxOf(p.o,p.c)&&body>p.body
    }
    fun valid(b:FixedCandle)=b.ts>0&&listOf(b.open,b.high,b.low,b.close,b.volume).all{it.isFinite()}&&
        b.low>0&&b.high>=maxOf(b.open,b.close)&&b.low<=minOf(b.open,b.close)&&b.volume>=0
    fun sessionBars(raw:List<FixedCandle>,minutes:Int,asOf:Long):List<FixedCandle>{
        if(minutes !in setOf(1,3,5,15)||asOf<=0)return emptyList()
        val day=Instant.ofEpochMilli(asOf).atZone(india).toLocalDate()
        val step=minutes*60_000L
        return raw.filter{valid(it)&&it.ts<=asOf-step}.groupBy{it.ts}
            .mapNotNull{(_,v)->v.distinct().singleOrNull()}.filter{
                val z=Instant.ofEpochMilli(it.ts).atZone(india)
                z.toLocalDate()==day&&z.toLocalTime()>=LocalTime.of(9,15)&&z.toLocalTime()<LocalTime.of(15,30)&&
                    (z.toLocalTime().toSecondOfDay()-LocalTime.of(9,15).toSecondOfDay())%(minutes*60)==0
            }.sortedBy{it.ts}
    }
    fun detect(raw:List<FixedCandle>,minutes:Int,asOf:Long,atrInput:Double?,ltp:Double?):List<Match>{
        val bars=sessionBars(raw,minutes,asOf)
        if(bars.isEmpty())return emptyList()
        val step=minutes*60_000L
        val tail=bars.takeLast(5)
        if(tail.zipWithNext().any{(x,y)->y.ts-x.ts!=step})return emptyList()
        val last=tail.last()
        if(asOf-(last.ts+step)>=step || last.high<=last.low)return emptyList()
        val prev=bars.dropLast(1).takeLast(20)
        val atr=atrInput?.takeIf{it.isFinite()&&it>0}?:prev.map{it.high-it.low}.average().takeIf{it.isFinite()&&it>0}?:return emptyList()
        val support=prev.minOfOrNull{it.low}
        val resistance=prev.maxOfOrNull{it.high}
        val vol=prev.map{it.volume}.average().takeIf{it>0}?.let{last.volume/it}
        val result=mutableListOf<Match>()
        for(side in listOf(1,-1)){
            fun b(x:FixedCandle)=if(side==1)B(x.open,x.high,x.low,x.close)else B(-x.open,-x.low,-x.high,-x.close)
            val observed=tail.map{b(it)}
            val count=observed.size
            val s=observed.last()
            val r=observed.getOrNull(count-2)?:s
            val q=observed.getOrNull(count-3)?:s
            val p=observed.getOrNull(count-4)?:s
            val a=observed.getOrNull(count-5)?:s
            val trendDown=count>=5&&p.c<a.c&&q.c<=p.c
            val trendUp=count>=5&&p.c>a.c&&q.c>=p.c
            val near=if(side==1)support?.let{abs(last.low-it)<=atr*.6}==true
                     else resistance?.let{abs(last.high-it)<=atr*.6}==true
            val bodyWick=s.r>0&&s.body<=s.r*.35&&s.down>=2*s.body&&s.up<=s.r*.15
            val upperShape=s.r>0&&s.body<=s.r*.35&&s.up>=2*s.body&&s.down<=s.r*.15
            val middleSmall=q.small||r.small
            val flags=listOf(
                trendDown&&near&&bodyWick,
                trendDown&&upperShape,
                trendDown&&s.doji&&s.down>=s.r*.65&&s.up<=s.r*.15,
                s.green&&s.body>=s.r*.90,
                trendDown&&s.green&&s.strong&&s.down<=s.r*.05,
                r.red&&s.green&&s.engulfs(r),
                r.red&&r.strong&&s.green&&s.small&&s.bodyInside(r),
                r.red&&r.strong&&s.doji&&s.bodyInside(r),
                r.red&&r.strong&&s.green&&s.o<r.l&&s.c>r.mid&&s.c<r.o,
                trendDown&&r.red&&s.green&&abs(s.l-r.l)<=atr*.08,
                r.red&&r.strong&&s.green&&s.strong&&s.l>r.h,
                r.red&&s.green&&s.strong&&s.o<r.l&&abs(s.c-r.c)<=atr*.08,
                q.red&&q.strong&&r.small&&maxOf(r.o,r.c)<q.mid&&s.green&&s.c>q.mid,
                q.red&&q.strong&&r.doji&&r.h<q.mid&&s.green&&s.c>q.mid,
                q.green&&r.green&&s.green&&q.strong&&r.strong&&s.strong&&q.c<r.c&&r.c<s.c&&r.o in q.o..q.c&&s.o in r.o..r.c,
                q.red&&r.green&&r.bodyInside(q)&&s.green&&s.c>q.o,
                q.red&&r.green&&r.engulfs(q)&&s.green&&s.c>r.c,
                a.green&&a.strong&&p.small&&q.small&&r.small&&p.inside(a)&&q.inside(a)&&r.inside(a)&&p.red&&q.red&&r.red&&s.green&&s.strong&&s.c>a.h,
                r.inside(q)&&s.green&&s.c>q.h,
                s.green&&s.h>r.h&&s.l<r.l&&s.c>r.h,
                q.red&&r.doji&&r.h<q.l&&s.green&&s.l>r.h,
                q.green&&r.green&&r.l>q.h&&s.red&&s.o in r.o..r.c&&s.c<r.l&&s.c>q.h,
                trendUp&&r.red&&s.green&&s.strong&&abs(s.o-r.o)<=atr*.08,
                p.green&&q.green&&r.green&&p.c<q.c&&q.c<r.c&&s.red&&s.o>=r.c&&s.c<p.o,
                r.doji&&r.up>=r.r*.30&&r.down>=r.r*.30&&s.green&&s.c>r.h
            )
            // Three-line strike reverses the orientation of the final bar; report
            // as a continuation hypothesis, not a claim of textbook parity.
            val needed=listOf(5,5,5,1,5,2,2,2,2,5,2,2,3,3,3,3,3,5,3,2,3,3,5,4,2)
            for(i in flags.indices)if(count>=needed[i]&&flags[i]){
                val pattern=if(side==1)catalog[i].bull else catalog[i].bear
                val buffer=maxOf(atr*.05,last.close*.0002)
                val entry=if(side==1)last.high+buffer else last.low-buffer
                val stop=if(side==1)last.low-buffer else last.high+buffer
                val risk=abs(entry-stop)
                val target=entry+side*1.5*risk
                // Trigger must still be ahead of the observed reference quote.
                // Already-crossed signals are not new prospective entries.
                if(!entry.isFinite()||entry<=0||stop<=0||target<=0||risk<=0||
                    ltp==null||!ltp.isFinite()||ltp<=0||side*(entry-ltp)<=0)continue
                val range=last.high-last.low
                result+=Match(pattern,side,entry,target,stop,last.ts,
                    abs(last.close-last.open)/range*100,
                    (last.high-maxOf(last.open,last.close))/range*100,
                    (minOf(last.open,last.close)-last.low)/range*100,
                    range/last.close*100,support,resistance,vol,
                    (if(near)"NEAR_LEVEL" else "NO_NEAR_LEVEL")+
                        (if(trendDown)" / PRIOR_OPPOSITE_MOVE" else if(trendUp)" / PRIOR_ALIGNED_MOVE" else " / MIXED"),atr)
            }
        }
        return result
    }
}
