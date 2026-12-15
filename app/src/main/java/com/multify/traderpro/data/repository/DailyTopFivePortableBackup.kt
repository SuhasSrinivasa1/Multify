package com.multify.traderpro.data.repository

import android.content.Context
import android.util.AtomicFile
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId

/**
 * Portable immutable, historical Daily Top Five journals. Deliberately excludes
 * active capture, settings, tokens, broker orders and current-session picks.
 * Restored files become available to future learning only at local restore time.
 */
internal object DailyTopFivePortableBackup {
    val lock=Any()
    private const val SCHEMA="daily-top-five-portable-v1"
    private const val LIMIT=16L*1024*1024
    private val pattern=Regex("(day|outcomes)-([0-9]{4}-[0-9]{2}-[0-9]{2})\\.json")
    private val gson=Gson()
    private fun dir(context:Context)=File(context.filesDir,"daily_top_five_v1").apply{mkdirs()}
    private fun hash(text:String)=MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun today()=LocalDate.now(ZoneId.of("Asia/Kolkata"))
    internal fun valid(name:String,text:String,today:LocalDate):Boolean=runCatching{
        val match=pattern.matchEntire(name)?:return false
        val date=LocalDate.parse(match.groupValues[2])
        if(date>=today || text.toByteArray(Charsets.UTF_8).size>LIMIT)return false
        val row=JsonParser.parseString(text).asJsonObject
        if(match.groupValues[1]=="day"){
            row.get("date").asString==date.toString()&&row.get("model").asString=="daily-top-five-v1"&&
                row.get("cutoffMs").asLong>0&&row.get("lockedAtMs").asLong>=row.get("cutoffMs").asLong&&
                row.get("candidates").isJsonArray&&row.get("picks").isJsonArray&&row.getAsJsonArray("picks").size()<=5&&
                row.get("learning").isJsonObject&&row.get("sources").isJsonObject
        }else{
            row.get("rows").isJsonObject&&row.get("examples").isJsonArray&&
                row.getAsJsonArray("examples").all{it.asJsonObject.get("day").asString==date.toString()}
        }
    }.getOrDefault(false)
    fun export(context:Context):String=synchronized(lock){
        val files=linkedMapOf<String,Map<String,String>>()
        var total=0L
        val date=today()
        val root=dir(context)
        // Never silently produce a truncated "complete" archive.
        for(file in root.listFiles().orEmpty().sortedBy{it.name}){
            val name=file.name
            val match=pattern.matchEntire(name)?:continue
            if(LocalDate.parse(match.groupValues[2])>=date)continue
            require(file.length()<=LIMIT){"Daily Top Five journal too large: $name"}
            val text=AtomicFile(file).readFully().toString(Charsets.UTF_8)
            require(valid(name,text,date)){"Invalid Daily Top Five journal: $name"}
            total+=text.toByteArray(Charsets.UTF_8).size
            require(total<=LIMIT){"Daily Top Five backup exceeds safe size"}
            files[name]=mapOf("sha256" to hash(text),"json" to text)
        }
        gson.toJson(mapOf("schema" to SCHEMA,"count" to files.size,"files" to files))
    }
    internal fun validatedEntries(json:String,date:LocalDate):Map<String,String>{
        val root=JsonParser.parseString(json).asJsonObject
        require(root.get("schema").asString==SCHEMA){"Unsupported Daily Top Five archive"}
        val files=root.getAsJsonObject("files")
        require(root.get("count").asInt==files.size()){"Daily Top Five file count mismatch"}
        var total=0L
        return files.entrySet().associate{(name,node)->
            val v=node.asJsonObject
            val text=v.get("json").asString
            total+=text.toByteArray(Charsets.UTF_8).size
            require(total<=LIMIT&&valid(name,text,date)&&hash(text)==v.get("sha256").asString){"Invalid Daily Top Five archive entry"}
            name to text
        }
    }
    fun restore(context:Context,json:String):Int=synchronized(lock){
        val entries=validatedEntries(json,today())
        val root=dir(context)
        var restored=0
        // Validate every entry before any mutation. Existing local history wins;
        // never pair foreign outcomes with conflicting local day picks.
        for((name,text) in entries.toSortedMap()){
            val file=File(root,name)
            if(file.exists())continue
            if(name.startsWith("outcomes-")){
                val dayName=name.replace("outcomes-","day-")
                val source=entries[dayName]?:continue
                val local=File(root,dayName)
                if(!local.exists()||AtomicFile(local).readFully().toString(Charsets.UTF_8)!=source)continue
            }
            val atom=AtomicFile(file)
            val out=atom.startWrite()
            try{out.write(text.toByteArray(Charsets.UTF_8));atom.finishWrite(out);restored++}
            catch(e:Throwable){atom.failWrite(out);throw e}
        }
        restored
    }
}
