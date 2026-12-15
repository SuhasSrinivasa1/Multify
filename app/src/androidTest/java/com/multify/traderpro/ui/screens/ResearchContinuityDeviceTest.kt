package com.multify.traderpro.ui.screens

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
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
    @Test fun portfolioFilterOptionsAreHiddenUntilOneControlOpens(){
        val selected=mutableStateOf("ALL")
        compose.setContent{MaterialTheme{PortfolioFilterMenu(selected.value){selected.value=it}}}
        compose.onNodeWithTag("portfolio-filter").assertExists()
        compose.onNodeWithText("Filter · All holdings").assertExists()
        compose.onNodeWithText("Profit").assertDoesNotExist()
        compose.onNodeWithTag("portfolio-filter").performClick()
        compose.onNodeWithText("Profit").performClick()
        compose.onNodeWithText("Filter · Profit").assertExists()
    }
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
