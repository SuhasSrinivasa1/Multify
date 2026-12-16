package com.multify.traderpro.engine

/** Prospective diagnostics only. No score, confirmation or order authority. */
internal object FixedTimingShadowPolicy {
    const val POLL_MS=15_000L
    const val MAX_WIRE_PER_DAY=12
    const val MAX_SYMBOLS=5
    const val MAX_WATCH_AGE_MS=90_000L
    fun canSample(now:Long,last:Long,used:Int,dueIn:Long,foreground:Boolean,
                  protection:Boolean,pendingSweep:Boolean,headroom:Int,ready:Boolean):Boolean =
        ready && !foreground && !protection && !pendingSweep && used<MAX_WIRE_PER_DAY &&
            dueIn>=25_000L && headroom>=12 && (last==0L || now-last>=POLL_MS)
    fun extension(price:Double,vwap:Double?,atr:Double?):Double? =
        if(vwap!=null&&atr!=null&&price.isFinite()&&vwap.isFinite()&&atr.isFinite()&&atr>0)
            (price-vwap)/atr else null
    fun risk(extension:Double?,rsi:Double?,rsiSlope:Double?,macdSlope:Double?):String =
        if(listOf(extension,rsi,rsiSlope,macdSlope).any{it==null||!it.isFinite()})"MISSING"
        else if(extension!!>4.0&&rsi!!>=70&&rsiSlope!!<0&&macdSlope!!<0)"EXTENDED_FADING"
        else "NOT_COMBINED"
    /** Equality of completed candle values, not merely timestamps; never supplies production inputs. */
    fun sameCompleted(a:List<FixedCandle>,b:List<FixedCandle>):Boolean =
        a.isNotEmpty()&&a==b&&a.zipWithNext().all{(x,y)->x.ts<y.ts}
}
