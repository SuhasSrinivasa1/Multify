package com.multify.traderpro.data.repository

import android.content.Context
import android.util.AtomicFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.multify.traderpro.engine.CandleHistoryPolicy as P
import com.multify.traderpro.engine.FixedCandle
import java.io.File
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Per-symbol compressed, atomic local cache. No broker calls or order state. */
internal class CandleHistoryCache(context:Context){
    private val dir=File(context.filesDir,"candle_history_5m_v1").apply{mkdirs()}
    private val prefs=context.getSharedPreferences("candle_history_schedule_v1",Context.MODE_PRIVATE)
    private val gson=Gson()
    private val type=object:TypeToken<List<FixedCandle>>(){}.type
    private fun file(symbol:String):AtomicFile{
        require(symbol.matches(Regex("[A-Z0-9&.\\-]{1,30}")))
        return AtomicFile(File(dir,symbol+".json.gz"))
    }
    @Synchronized fun read(symbol:String):List<FixedCandle> = runCatching{
        GZIPInputStream(file(symbol).openRead()).bufferedReader().use{gson.fromJson<List<FixedCandle>>(it,type)}
    }.getOrNull().orEmpty()
    @Synchronized fun merge(symbol:String,fresh:List<FixedCandle>,asOf:Long):List<FixedCandle>{
        val old=read(symbol)
        val bars=P.merge(old,fresh,asOf)
        if(bars.isEmpty()||bars==old)return bars
        if(dir.usableSpace<512L*1024*1024)return bars
        val target=file(symbol)
        val bytes=java.io.ByteArrayOutputStream().also{buffer->
            GZIPOutputStream(buffer).bufferedWriter().use{gson.toJson(bars,type,it)}
        }.toByteArray()
        val existing=dir.listFiles().orEmpty().filter{it.name.endsWith(".json.gz")}
        val total=existing.sumOf{it.length()}
        if(total-target.baseFile.length()+bytes.size>256L*1024*1024)return bars
        val out=target.startWrite()
        try{out.write(bytes);target.finishWrite(out)}catch(e:Throwable){target.failWrite(out);throw e}
        return bars
    }
    @Synchronized fun next(date:LocalDate,universe:List<String>,now:Long):String?{
        if(universe.isEmpty()||dir.usableSpace<512L*1024*1024)return null
        val day=date.toString()
        val attempts=if(prefs.getString("day","")==day)prefs.getInt("attempts",0)else 0
        if(attempts>=P.NIGHTLY_ATTEMPTS||now-prefs.getLong("last_attempt",0L)<P.NIGHTLY_SPACING_MS)return null
        return universe[Math.floorMod(prefs.getInt("cursor",0),universe.size)]
    }
    @Synchronized fun reserve(date:LocalDate,universe:List<String>,symbol:String,now:Long):Boolean{
        if(next(date,universe,now)!=symbol)return false
        val day=date.toString()
        val attempts=if(prefs.getString("day","")==day)prefs.getInt("attempts",0)else 0
        return prefs.edit().putString("day",day).putInt("attempts",attempts+1)
            .putLong("last_attempt",now).putInt("cursor",Math.floorMod(prefs.getInt("cursor",0)+1,universe.size)).commit()
    }
    @Synchronized fun cachedSymbols():Set<String> = dir.listFiles().orEmpty().filter{it.name.endsWith(".json.gz")}.map{it.name.removeSuffix(".json.gz")}.toSet()
    @Synchronized fun coveredSymbols():Int=cachedSymbols().size
}
