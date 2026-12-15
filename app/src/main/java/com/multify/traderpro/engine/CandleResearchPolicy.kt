package com.multify.traderpro.engine

import kotlin.math.abs
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Intraday candle recognizers and context evidence. Research only; no Fixed or order authority. */
object CandleResearchPolicy {
    const val VERSION = "CANDLE_RESEARCH_V3_HISTORY_CONTEXT"
    val india: ZoneId = ZoneId.of("Asia/Kolkata")

    data class Match(
        val pattern:String,val side:Int,val entry:Double,val target:Double,val stop:Double,
        val barAtMs:Long,val bodyPct:Double,val upperWickPct:Double,val lowerWickPct:Double,
        val rangePct:Double,val support:Double?,val resistance:Double?,val relativeVolume:Double?,
        val context:String,val atr:Double,
        val trendRegime:String="UNKNOWN",val companionTrend:String="UNKNOWN",
        val multiTimeframeAgreement:String="UNKNOWN",val volumeBaseline:String="UNKNOWN",
        val vwap:Double?=null,val vwapDistanceAtr:Double?=null,
        val supportDistanceAtr:Double?=null,val resistanceDistanceAtr:Double?=null,
        val marketBreadthPct:Double?=null,val marketRegime:String="UNKNOWN",
        val patternFamily:String="UNKNOWN",val qualityScore:Int?=null,
        val qualityComponents:String="",val discoverySource:String="UNSPECIFIED",
        val fixedOverlap:Boolean=false,val fixedDirectionalAgreement:Boolean=false,
        val logicVersion:String=VERSION,val historicalContext:CandleHistoryPolicy.Context?=null
    )
    data class Spec(val bull:String,val bear:String)

    // 37 symmetric pairs = 74 directional research recognizers. Gap-heavy daily patterns
    // are intentionally not faked as 5m/15m signals when the required session-gap evidence
    // is unavailable. The library is a feature catalogue, not 74 live strategies.
    val catalog = listOf(
        Spec("Hammer at support","Shooting star at resistance"),
        Spec("Inverted hammer","Hanging man"),
        Spec("Dragonfly doji at support","Gravestone doji at resistance"),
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
        Spec("Bullish inside-bar breakout","Bearish inside-bar breakdown"),
        Spec("Bullish outside bar","Bearish outside bar"),
        Spec("Bullish abandoned baby","Bearish abandoned baby"),
        Spec("Bullish tasuki gap","Bearish tasuki gap"),
        Spec("Bullish separating lines","Bearish separating lines"),
        Spec("Bullish three-line strike","Bearish three-line strike"),
        Spec("Bullish long-legged doji breakout","Bearish long-legged doji breakdown"),
        Spec("Bullish pin bar at support","Bearish pin bar at resistance"),
        Spec("Bullish spinning top at support","Bearish spinning top at resistance"),
        Spec("Bullish doji star","Bearish doji star"),
        Spec("NR4 bullish breakout","NR4 bearish breakdown"),
        Spec("NR7 bullish breakout","NR7 bearish breakdown"),
        Spec("Bullish Hikkake","Bearish Hikkake"),
        Spec("Bullish Fakey / false breakdown","Bearish Fakey / false breakout"),
        Spec("Two-bar bullish reversal","Two-bar bearish reversal"),
        Spec("Three-bar bullish play","Three-bar bearish play"),
        Spec("Bullish key reversal bar","Bearish key reversal bar"),
        Spec("Bullish long line","Bearish long line"),
        Spec("Matching low","Matching high")
    )

    private data class B(val o:Double,val h:Double,val l:Double,val c:Double) {
        val r get()=h-l
        val body get()=abs(c-o)
        val up get()=h-maxOf(o,c)
        val down get()=minOf(o,c)-l
        val green get()=c>o
        val red get()=c<o
        val doji get()=r>0&&body<=r*.10
        val strong get()=r>0&&body>=r*.60
        val small get()=r>0&&body<=r*.30
        val mid get()=(o+c)/2
        fun inside(p:B)=h<=p.h&&l>=p.l
        fun bodyInside(p:B)=maxOf(o,c)<=maxOf(p.o,p.c)&&minOf(o,c)>=minOf(p.o,p.c)
        fun engulfs(p:B)=minOf(o,c)<=minOf(p.o,p.c)&&maxOf(o,c)>=maxOf(p.o,p.c)&&body>p.body
    }
    private data class Trend(val regime:String,val ema9:Double?,val ema20:Double?,
        val ema50:Double?,val slopeAtr:Double?,val ageBars:Int)
    private data class VolumeEvidence(val ratio:Double?,val baseline:String)

    fun valid(b:FixedCandle)=b.ts>0&&listOf(b.open,b.high,b.low,b.close,b.volume).all{it.isFinite()}&&
        b.low>0&&b.high>=maxOf(b.open,b.close)&&b.low<=minOf(b.open,b.close)&&b.volume>=0

    /** All completed, correctly aligned bars across recent sessions; no look-ahead. */
    fun historyBars(raw:List<FixedCandle>,minutes:Int,asOf:Long):List<FixedCandle>{
        if(minutes !in setOf(1,3,5,15)||asOf<=0)return emptyList()
        val step=minutes*60_000L
        return raw.filter{valid(it)&&it.ts<=asOf-step}.groupBy{it.ts}
            .mapNotNull{(_,v)->v.distinct().singleOrNull()}.filter{
                val z=Instant.ofEpochMilli(it.ts).atZone(india)
                z.toLocalTime()>=LocalTime.of(9,15)&&z.toLocalTime()<LocalTime.of(15,30)&&
                    (z.toLocalTime().toSecondOfDay()-LocalTime.of(9,15).toSecondOfDay())%(minutes*60)==0
            }.sortedBy{it.ts}
    }
    fun sessionBars(raw:List<FixedCandle>,minutes:Int,asOf:Long):List<FixedCandle>{
        val day=Instant.ofEpochMilli(asOf).atZone(india).toLocalDate()
        return historyBars(raw,minutes,asOf).filter{
            Instant.ofEpochMilli(it.ts).atZone(india).toLocalDate()==day
        }
    }

    /** Aggregate only complete, contiguous groups of three 5m bars into a 15m bar. */
    fun aggregate5mTo15m(raw:List<FixedCandle>,asOf:Long):List<FixedCandle>{
        val five=historyBars(raw,5,asOf)
        return five.groupBy{it.ts/900_000L}.values.mapNotNull{group->
            val g=group.sortedBy{it.ts}
            if(g.size!=3||g[1].ts-g[0].ts!=300_000L||g[2].ts-g[1].ts!=300_000L||
                g[2].ts+300_000L>asOf)return@mapNotNull null
            FixedCandle(g[0].ts,g[0].open,g.maxOf{it.high},g.minOf{it.low},
                g[2].close,g.sumOf{it.volume})
        }.sortedBy{it.ts}
    }

    private fun ema(values:List<Double>,period:Int):Double?{
        if(values.size<period)return null
        val alpha=2.0/(period+1.0)
        var value=values.take(period).average()
        for(x in values.drop(period))value+=alpha*(x-value)
        return value.takeIf{it.isFinite()&&it>0}
    }
    private fun trueRangeAtr(bars:List<FixedCandle>,period:Int=14):Double?{
        val tail=bars.takeLast(period+1)
        if(tail.size<2)return null
        val tr=tail.drop(1).mapIndexed{index,b->
            val previous=tail[index].close
            maxOf(b.high-b.low,abs(b.high-previous),abs(b.low-previous))
        }.filter{it.isFinite()&&it>0}
        return tr.takeIf{it.size>=minOf(5,period)}?.average()?.takeIf{it.isFinite()&&it>0}
    }
    private fun trendContext(history:List<FixedCandle>,beforeTs:Long,atr:Double):Trend{
        val bars=history.filter{it.ts<beforeTs}.takeLast(160)
        val closes=bars.map{it.close}
        if(closes.size<5)return Trend("INSUFFICIENT_HISTORY",null,null,null,null,0)
        val e9=ema(closes,9);val e20=ema(closes,20);val e50=ema(closes,50)
        val previousE20=if(closes.size>=23)ema(closes.dropLast(3),20) else null
        val slope=if(e20!=null&&previousE20!=null&&atr>0)(e20-previousE20)/atr else null
        val local=closes.takeLast(6)
        val rising=local.zipWithNext().count{(a,b)->b>a}
        val falling=local.zipWithNext().count{(a,b)->b<a}
        val regime=when{
            e9!=null&&e20!=null&&e50!=null&&e9>e20&&e20>e50&&(slope?:0.0)>0.02->"UPTREND"
            e9!=null&&e20!=null&&e50!=null&&e9<e20&&e20<e50&&(slope?:0.0)<-0.02->"DOWNTREND"
            e9!=null&&e20!=null&&e9>e20&&(slope?:0.0)>0.04->"UPTREND"
            e9!=null&&e20!=null&&e9<e20&&(slope?:0.0)<-0.04->"DOWNTREND"
            slope!=null&&kotlin.math.abs(slope)<0.035->"RANGE"
            rising>=4&&local.last()>local.first()*1.001->"UPTREND"
            falling>=4&&local.last()<local.first()*.999->"DOWNTREND"
            else->"MIXED"
        }
        val age=when(regime){
            "UPTREND"->if(e20==null)rising else bars.asReversed().takeWhile{it.close>e20}.size
            "DOWNTREND"->if(e20==null)falling else bars.asReversed().takeWhile{it.close<e20}.size
            else->0
        }
        return Trend(regime,e9,e20,e50,slope,age)
    }
    private fun volumeEvidence(history:List<FixedCandle>,last:FixedCandle):VolumeEvidence{
        if(last.volume<=0)return VolumeEvidence(null,"NO_VOLUME")
        val slot=Instant.ofEpochMilli(last.ts).atZone(india).toLocalTime().toSecondOfDay()
        val sameSlot=history.filter{it.ts<last.ts&&
            Instant.ofEpochMilli(it.ts).atZone(india).toLocalTime().toSecondOfDay()==slot&&it.volume>0}
            .takeLast(10).map{it.volume}
        if(sameSlot.size>=2)return VolumeEvidence(last.volume/sameSlot.average(),"SAME_TIME_OF_DAY")
        val prior=history.filter{it.ts<last.ts}.takeLast(20).map{it.volume}.filter{it>0}
        return VolumeEvidence(prior.takeIf{it.size>=5}?.let{last.volume/it.average()},"PRIOR_20_BAR_FALLBACK")
    }
    private fun sessionVwap(bars:List<FixedCandle>):Double?{
        val valid=bars.filter{it.volume>0}
        val volume=valid.sumOf{it.volume}
        if(volume<=0)return null
        return valid.sumOf{((it.high+it.low+it.close)/3.0)*it.volume}/volume
    }
    private fun family(pattern:String):String{
        val p=pattern.lowercase()
        return when{
            "spinning" in p||"doji" in p->"INDECISION"
            "nr4" in p||"nr7" in p||"hikkake" in p||"fakey" in p||"inside-bar" in p->"BREAKOUT"
            "three methods" in p||"tasuki" in p||"separating" in p||"line strike" in p||"three-bar play" in p->"CONTINUATION"
            "marubozu" in p||"long line" in p->"MOMENTUM"
            else->"REVERSAL"
        }
    }
    private fun marketRegime(breadth:Double?):String=when{
        breadth==null->"UNKNOWN"
        breadth>=60.0->"BROAD_UP"
        breadth<=40.0->"BROAD_DOWN"
        else->"MIXED"
    }
    private fun qualityScore(
        side:Int,pattern:String,trend:String,locationDistance:Double?,volume:Double?,
        bodyPct:Double,upperPct:Double,lowerPct:Double,roomR:Double?
    ):Pair<Int?,String>{
        val location=when{locationDistance==null->0;locationDistance<=.6->2;locationDistance<=1.5->1;else->0}
        val f=family(pattern)
        val trendScore=when(f){
            "REVERSAL"->if((side==1&&trend=="DOWNTREND")||(side==-1&&trend=="UPTREND"))2 else if(trend in setOf("MIXED","RANGE","INSUFFICIENT_HISTORY"))1 else 0
            "CONTINUATION","BREAKOUT"->if((side==1&&trend=="UPTREND")||(side==-1&&trend=="DOWNTREND"))2 else if(trend in setOf("MIXED","RANGE","INSUFFICIENT_HISTORY"))1 else 0
            else->1
        }
        val volumeScore=volume?.let{if(it>=1.5)2 else if(it>=1.0)1 else 0}
        val wick=maxOf(upperPct,lowerPct)
        val candle=if(bodyPct>=60||wick>=65)2 else if(bodyPct>=35||wick>=45)1 else 0
        // Signals are recorded before their breakout trigger; this component can award
        // room-to-obstacle evidence, but never claims the breakout has already confirmed.
        val confirmation=if(roomR!=null&&roomR>=1.5)1 else 0
        if(volumeScore==null)return null to "location=$location;trend=$trendScore;volume=UNKNOWN;candle=$candle;room_rr=$confirmation"
        val score=location+trendScore+volumeScore+candle+confirmation
        return score to "location=$location;trend=$trendScore;volume=$volumeScore;candle=$candle;room_rr=$confirmation"
    }

    fun detect(
        raw:List<FixedCandle>,minutes:Int,asOf:Long,atrInput:Double?,ltp:Double?,
        marketBreadthPct:Double?=null,companionBars:List<FixedCandle>?=null,
        companionMinutes:Int?=null
    ):List<Match>{
        val history=historyBars(raw,minutes,asOf)
        val bars=sessionBars(raw,minutes,asOf)
        if(bars.isEmpty())return emptyList()
        val step=minutes*60_000L
        val tail=bars.takeLast(7)
        val last=tail.last()
        if(asOf-(last.ts+step)>=step||last.high<=last.low)return emptyList()
        val atr=atrInput?.takeIf{it.isFinite()&&it>0}?:trueRangeAtr(history)?:return emptyList()
        val prev=bars.dropLast(1).takeLast(20)
        val support=prev.minOfOrNull{it.low}
        val resistance=prev.maxOfOrNull{it.high}
        val supportDistance=support?.let{k->kotlin.math.abs(last.close-k)/atr}
        val resistanceDistance=resistance?.let{k->kotlin.math.abs(k-last.close)/atr}
        val vol=volumeEvidence(history,last)
        val vwap=sessionVwap(bars)
        val vwapDistance=vwap?.let{(last.close-it)/atr}
        val breadth=marketBreadthPct?.takeIf{it.isFinite()&&it in 0.0..100.0}
        val mkt=marketRegime(breadth)
        val companionHistory=if(companionBars!=null&&companionMinutes!=null&&companionMinutes in setOf(5,15))
            historyBars(companionBars,companionMinutes!!,asOf) else emptyList()
        val results=mutableListOf<Match>()
        val historicalContext=CandleHistoryPolicy.context(history,minutes,asOf)

        // Trend is measured strictly before the first candle of each pattern window.
        fun trendBefore(patternLength:Int)=trendContext(history,last.ts-(patternLength-1)*step,atr)
        val lengths=intArrayOf(1,1,1,1,1,2,2,2,2,2,2,2,3,3,3,3,3,5,3,2,3,3,2,4,2,1,1,2,4,7,3,3,2,3,2,1,2)
        val trendByLength=lengths.distinct().associateWith{trendBefore(it)}
        val companionByLength=lengths.distinct().associateWith{n->
            if(companionHistory.isEmpty())Trend("UNKNOWN",null,null,null,null,0)
            else trendContext(companionHistory,last.ts-(n-1)*step,atr)
        }
        fun contiguous(n:Int):Boolean{
            val w=tail.takeLast(n)
            return w.size==n&&w.zipWithNext().all{(x,y)->y.ts-x.ts==step}
        }

        for(side in listOf(1,-1)){
            fun b(x:FixedCandle)=if(side==1)B(x.open,x.high,x.low,x.close)else B(-x.open,-x.low,-x.high,-x.close)
            val observed=tail.map{b(it)}
            val count=observed.size
            val s=observed.last()
            val r=observed.getOrNull(count-2)?:s
            val q=observed.getOrNull(count-3)?:s
            val p=observed.getOrNull(count-4)?:s
            val a=observed.getOrNull(count-5)?:s
            fun down(n:Int):Boolean{
                val t=trendByLength[n]?.regime
                return if(side==1)t=="DOWNTREND" else t=="UPTREND"
            }
            fun up(n:Int):Boolean{
                val t=trendByLength[n]?.regime
                return if(side==1)t=="UPTREND" else t=="DOWNTREND"
            }
            val near=if(side==1)support?.let{k->kotlin.math.abs(last.low-k)<=atr*.6}==true
                else resistance?.let{k->kotlin.math.abs(last.high-k)<=atr*.6}==true
            val bodyFloor=maxOf(.01,abs(s.o)*.00005)
            val bodyWick=s.r>0&&s.body>=bodyFloor&&s.body<=s.r*.35&&s.down>=2*s.body&&s.up<=s.r*.15
            val upperShape=s.r>0&&s.body>=bodyFloor&&s.body<=s.r*.35&&s.up>=2*s.body&&s.down<=s.r*.15
            val pinLower=s.r>0&&s.body>=bodyFloor&&s.down>=2.5*s.body&&(s.c-s.l)/s.r>=.75
            val spinning=s.r>0&&s.small&&s.up>=s.r*.25&&s.down>=s.r*.25
            val nr4=contiguous(4)&&s.r<=observed.takeLast(4).minOf{it.r}&&s.r<=atr*.8
            val nr7=contiguous(7)&&s.r<=observed.takeLast(7).minOf{it.r}&&s.r<=atr*.75
            val flags=listOf(
                down(1)&&near&&bodyWick,
                down(1)&&upperShape,
                down(1)&&near&&s.doji&&s.down>=s.r*.65&&s.up<=s.r*.15,
                s.green&&s.body>=s.r*.90,
                down(1)&&s.green&&s.strong&&s.down<=s.r*.05,
                down(2)&&r.red&&s.green&&s.engulfs(r),
                down(2)&&r.red&&r.strong&&s.green&&s.small&&s.bodyInside(r),
                down(2)&&r.red&&r.strong&&s.doji&&s.bodyInside(r),
                down(2)&&r.red&&r.strong&&s.green&&s.o<r.l&&s.c>r.mid&&s.c<r.o,
                down(2)&&r.red&&s.green&&kotlin.math.abs(s.l-r.l)<=atr*.08,
                down(2)&&r.red&&r.strong&&s.green&&s.strong&&s.l>r.h,
                down(2)&&r.red&&s.green&&s.strong&&s.o<r.l&&kotlin.math.abs(s.c-r.c)<=atr*.08,
                down(3)&&q.red&&q.strong&&r.small&&maxOf(r.o,r.c)<q.mid&&s.green&&s.c>q.mid,
                down(3)&&q.red&&q.strong&&r.doji&&r.h<q.mid&&s.green&&s.c>q.mid,
                q.green&&r.green&&s.green&&q.strong&&r.strong&&s.strong&&q.c<r.c&&r.c<s.c&&r.o in q.o..q.c&&s.o in r.o..r.c,
                down(3)&&q.red&&r.green&&r.bodyInside(q)&&s.green&&s.c>q.o,
                down(3)&&q.red&&r.green&&r.engulfs(q)&&s.green&&s.c>r.c,
                up(5)&&a.green&&a.strong&&p.small&&q.small&&r.small&&p.inside(a)&&q.inside(a)&&r.inside(a)&&p.red&&q.red&&r.red&&s.green&&s.strong&&s.c>a.h,
                r.inside(q)&&s.green&&s.c>q.h,
                s.green&&s.h>r.h&&s.l<r.l&&s.c>r.h,
                down(3)&&q.red&&r.doji&&r.h<q.l&&s.green&&s.l>r.h,
                up(3)&&q.green&&r.green&&r.l>q.h&&s.red&&s.o in r.o..r.c&&s.c<r.l&&s.c>q.h,
                up(2)&&r.red&&s.green&&s.strong&&kotlin.math.abs(s.o-r.o)<=atr*.08,
                up(4)&&p.green&&q.green&&r.green&&p.c<q.c&&q.c<r.c&&s.red&&s.o>=r.c&&s.c<p.o,
                r.doji&&r.up>=r.r*.30&&r.down>=r.r*.30&&s.green&&s.c>r.h,
                down(1)&&near&&pinLower,
                down(1)&&near&&spinning,
                down(2)&&near&&r.red&&r.strong&&s.doji,
                nr4,
                nr7,
                r.inside(q)&&s.l<r.l&&s.c in r.l..r.h,
                r.inside(q)&&s.l<q.l&&s.c>q.l&&s.c<q.h,
                down(2)&&r.red&&s.green&&s.body>=s.r*.5&&s.c>r.mid,
                up(3)&&q.green&&q.strong&&r.small&&r.inside(q)&&s.green&&s.strong&&s.c>q.h,
                down(2)&&s.l<r.l&&s.c>r.h&&s.green,
                s.green&&s.body>=s.r*.65&&s.r>=atr*1.5,
                down(2)&&r.red&&s.red&&kotlin.math.abs(r.c-s.c)<=atr*.08
            )
            for(i in flags.indices){
                val patternLength=lengths[i]
                if(!flags[i]||!contiguous(patternLength))continue
                val pattern=if(side==1)catalog[i].bull else catalog[i].bear
                val window=bars.takeLast(patternLength)
                val patternHigh=window.maxOf{it.high}
                val patternLow=window.minOf{it.low}
                val buffer=maxOf(atr*.05,last.close*.0002)
                val entry=if(side==1)patternHigh+buffer else patternLow-buffer
                val stop=if(side==1)patternLow-buffer else patternHigh+buffer
                val risk=kotlin.math.abs(entry-stop)
                val target=entry+side*1.5*risk
                if(!entry.isFinite()||entry<=0||stop<=0||target<=0||risk<=0||
                    ltp==null||!ltp.isFinite()||ltp<=0||side*(entry-ltp)<=0)continue
                val range=last.high-last.low
                val bodyPct=abs(last.close-last.open)/range*100
                val upperPct=(last.high-maxOf(last.open,last.close))/range*100
                val lowerPct=(minOf(last.open,last.close)-last.low)/range*100
                val trend=trendByLength[patternLength]?:Trend("UNKNOWN",null,null,null,null,0)
                val companion=companionByLength[patternLength]?.regime?:"UNKNOWN"
                val agreement=when{
                    trend.regime=="UPTREND"&&companion=="UPTREND"->"ALIGNED_UP"
                    trend.regime=="DOWNTREND"&&companion=="DOWNTREND"->"ALIGNED_DOWN"
                    trend.regime in setOf("UNKNOWN","INSUFFICIENT_HISTORY")||companion in setOf("UNKNOWN","INSUFFICIENT_HISTORY")->"UNKNOWN"
                    else->"DIVERGENT_OR_MIXED"
                }
                val distance=if(side==1)supportDistance else resistanceDistance
                val obstacle=if(side==1)resistance else support
                val room=if(obstacle==null)null else if(side==1)(obstacle-entry)/risk else (entry-obstacle)/risk
                val quality=qualityScore(side,pattern,trend.regime,distance,vol.ratio,
                    bodyPct,upperPct,lowerPct,room)
                val context=(if(near)"NEAR_LEVEL" else "NO_NEAR_LEVEL")+
                    " / PRIOR_"+trend.regime+
                    " / "+agreement
                results+=Match(pattern,side,entry,target,stop,last.ts,bodyPct,upperPct,lowerPct,
                    range/last.close*100,support,resistance,vol.ratio,context,atr,
                    trendRegime=trend.regime,companionTrend=companion,
                    multiTimeframeAgreement=agreement,volumeBaseline=vol.baseline,
                    vwap=vwap,vwapDistanceAtr=vwapDistance,
                    supportDistanceAtr=supportDistance,resistanceDistanceAtr=resistanceDistance,
                    marketBreadthPct=breadth,marketRegime=mkt,patternFamily=family(pattern),
                    qualityScore=quality.first,qualityComponents=quality.second,historicalContext=historicalContext)
            }
        }
        return results
    }
}
