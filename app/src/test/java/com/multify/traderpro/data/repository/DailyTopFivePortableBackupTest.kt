package com.multify.traderpro.data.repository

import org.junit.Assert.*
import org.junit.Test
import com.google.gson.Gson
import java.time.LocalDate
import java.security.MessageDigest

class DailyTopFivePortableBackupTest {
    private val today=LocalDate.parse("2026-12-15")
    private val name="outcomes-2026-12-14.json"
    private val json="""{"rows":{},"examples":[]}"""
    private fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun archive(key:String=name,body:String=json,checksum:String=hash(body),count:Int=1)=Gson().toJson(
        mapOf("schema" to "daily-top-five-portable-v1","count" to count,"files" to mapOf(key to mapOf("json" to body,"sha256" to checksum))))
    @Test fun verifiesIdentityAndChecksumBeforeRestore(){
        assertEquals(mapOf(name to json),DailyTopFivePortableBackup.validatedEntries(archive(),today))
        assertTrue(runCatching{DailyTopFivePortableBackup.validatedEntries(archive(checksum="wrong"),today)}.isFailure)
        assertTrue(runCatching{DailyTopFivePortableBackup.validatedEntries(archive(count=2),today)}.isFailure)
    }
    @Test fun rejectsTraversalCurrentSessionAndMismatchedDate(){
        assertFalse(DailyTopFivePortableBackup.valid("../"+name,json,today))
        assertFalse(DailyTopFivePortableBackup.valid("outcomes-2026-12-15.json",json,today))
        assertFalse(DailyTopFivePortableBackup.valid(name,"""{"rows":{},"examples":[{"day":"2026-12-13"}]}""",today))
    }
}
