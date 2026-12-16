package com.multify.traderpro.ui.screens

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.multify.traderpro.data.repository.DailyTopFivePortableBackup
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** No credentials, broker calls or real trade interactions. Emulator/device acceptance subset. */
class ResearchContinuityDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun fixedAndSafetyEmptyStateRender(){
        compose.setContent{MaterialTheme{LiteFixedScreen(TraderUiState(),onScan={},onBuy={})}}
        compose.onNodeWithTag("fixed-screen").assertExists()
        compose.onNodeWithText("No actionable BUY now").assertExists()
    }
    @Test fun rangeWithoutEvidenceRendersNoConfirmedCandidate(){
        compose.setContent{MaterialTheme{LiteRangeScreen(TraderUiState())}}
        compose.onNodeWithTag("working-range-screen").assertExists()
        compose.onNodeWithText("No confirmed range candidates").assertExists()
    }
    @Test fun equitySwingViewCanBeSelected(){
        compose.setContent{MaterialTheme{LargeCapResearchScreen(TraderUiState(),onRefresh={})}}
        compose.onNodeWithText("Swing",substring=false).performClick()
        compose.onNodeWithText("Swing history incomplete",substring=true).assertExists()
    }
    @Test fun candleOneSideRestoreRejectsOverlappingEpisodesAndPreservesLegacy(){
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val temp=File(base.cacheDir,"candle-one-side-"+UUID.randomUUID()).apply{mkdirs()}
        val context=object:ContextWrapper(base){override fun getFilesDir():File=temp}
        val store=com.multify.traderpro.data.repository.CandleResearchStore(context)
        val gson=com.google.gson.Gson()
        val at=java.time.ZonedDateTime.parse("2026-12-15T10:30:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
        fun row(side:Int,minutes:Int,legacy:Boolean=false):com.multify.traderpro.data.repository.CandleResearchStore.Row{
            val pattern=if(side==1)"NR4 bullish breakout" else "NR4 bearish breakdown"
            val barAt=at-minutes*60_000L
            val match=com.multify.traderpro.engine.CandleResearchPolicy.Match(pattern,side,100.0,
                100.0+side*3,100.0-side*2,barAt,20.0,40.0,40.0,1.0,98.0,102.0,1.1,"test",2.0,
                logicVersion=if(legacy)com.multify.traderpro.engine.CandleResearchPolicy.VERSION
                    else com.multify.traderpro.engine.CandleOneSidePolicy.VERSION)
            return com.multify.traderpro.data.repository.CandleResearchStore.Row(
                "TRIVENI|"+minutes+"|"+barAt+"|"+pattern,"TRIVENI",minutes,at,match)
        }
        try{
            val initial=store.snapshot()
            assertEquals(2,store.restore(gson.toJson(initial.copy(rows=listOf(row(1,15),row(-1,5),row(-1,15,true))))))
            val snapshot=store.snapshot()
            assertEquals(2,snapshot.rows.size)
            assertEquals(1,snapshot.overall.events)
            assertEquals(1,snapshot.rows.count{it.match.logicVersion==com.multify.traderpro.engine.CandleOneSidePolicy.VERSION})
            val bar=com.multify.traderpro.engine.FixedCandle(at,99.0,99.5,97.0,98.0,100.0)
            store.evaluate(listOf(com.multify.traderpro.data.repository.CandleResearchStore.Input(
                "TRIVENI",15,listOf(bar),at+900_000L,2.0,98.0)),at+900_000L,detectNew=false)
            val result=store.snapshot().rows.single{it.match.logicVersion==com.multify.traderpro.engine.CandleOneSidePolicy.VERSION}
            assertEquals("INVALIDATED_BEFORE_TRIGGER",result.status)
            assertNull(result.netPct)
            assertEquals(0,store.restore(gson.toJson(initial.copy(rows=listOf(row(-1,5))))))
        }finally{temp.deleteRecursively()}
    }
    @Test fun isolatedPortableHistoricalRoundTripPreservesExistingDay(){
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val temp=File(base.cacheDir,"portable-test-"+UUID.randomUUID()).apply{mkdirs()}
        fun context(name:String):Context=object:ContextWrapper(base){
            private val testDir=File(temp,name).apply{mkdirs()}
            override fun getFilesDir():File=testDir
        }
        try{
            val source=context("source")
            val destination=context("destination")
            val day=LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1).toString()
            val dir=File(source.filesDir,"daily_top_five_v1").apply{mkdirs()}
            val dayFile="day-"+day+".json"
            val outcomes="outcomes-"+day+".json"
            val data="""{"date":"$day","model":"daily-top-five-v1","cutoffMs":1,"lockedAtMs":2,"candidates":[],"picks":[],"learning":{},"sources":{}}"""
            File(dir,dayFile).writeText(data)
            File(dir,outcomes).writeText("""{"rows":{},"examples":[]}""")
            val archive=DailyTopFivePortableBackup.export(source)
            assertEquals(2,DailyTopFivePortableBackup.restore(destination,archive))
            assertEquals(data,File(destination.filesDir,"daily_top_five_v1/"+dayFile).readText())
            assertEquals(0,DailyTopFivePortableBackup.restore(destination,archive))
        }finally{temp.deleteRecursively()}
    }
}
