package com.multify.traderpro.data.network

import com.google.gson.JsonParser
import java.util.ArrayDeque
import java.util.Locale

/** Bounded research-only client-clock evidence from actual network leaders. */
internal object ResearchLtpBatchJournal {
    private const val CAPACITY=256
    private const val MAX_BYTES=64*1024
    private const val MAX_AGE_MS=10*60_000L
    private data class Batch(val account:String,val started:Long,val receipt:Long,val requested:Set<String>,val bytes:ByteArray)
    data class Sample(val account:String,val started:Long,val receipt:Long,val price:Double)
    private val batches=ArrayDeque<Batch>()
    private fun symbol(raw:String)=raw.removePrefix("NSE_").uppercase(Locale.US)
    @Synchronized fun record(account:String,started:Long,receipt:Long,requestSymbols:String,bytes:ByteArray) {
        if(started<=0L||receipt<started||bytes.size>MAX_BYTES||account !in setOf("ALPHA","BETA"))return
        val requested=requestSymbols.split(',').filter{it.startsWith("NSE_")}.map(::symbol).toSet()
        if(requested.isEmpty()||requested.size>50)return
        while(batches.isNotEmpty()&&(batches.size>=CAPACITY||batches.peekFirst().receipt<receipt-MAX_AGE_MS))batches.removeFirst()
        batches.addLast(Batch(account,started,receipt,requested,bytes))
    }
    internal fun decode(bytes:ByteArray,requested:Set<String>):Map<String,Double> = runCatching {
        val obj=JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
        if(!obj.get("status").asString.equals("SUCCESS",true))return@runCatching emptyMap()
        val prices=linkedMapOf<String,Double>()
        for((key,value) in obj.getAsJsonObject("payload").entrySet()){
            val sym=symbol(key)
            if(sym !in requested)continue
            val price=runCatching{value.asDouble}.getOrNull()?:continue
            if(price.isFinite()&&price>0.0)prices[sym]=price
        }
        prices
    }.getOrDefault(emptyMap())
    fun samplesFor(symbols:Set<String>,since:Long,now:Long):Map<String,List<Sample>> {
        val snapshot=synchronized(this){batches.filter{it.receipt>since&&it.receipt<=now&&
            now-it.receipt<=MAX_AGE_MS&&it.requested.any{sym->sym in symbols}}}
        val result=linkedMapOf<String,MutableList<Sample>>()
        for(b in snapshot.sortedBy{it.receipt})
            for((sym,price) in decode(b.bytes,b.requested.intersect(symbols)))
                result.getOrPut(sym){mutableListOf()}.add(Sample(b.account,b.started,b.receipt,price))
        return result
    }
}
