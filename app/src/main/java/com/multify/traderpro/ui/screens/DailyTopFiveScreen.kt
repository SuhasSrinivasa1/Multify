package com.multify.traderpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multify.traderpro.data.repository.DailyTopFiveRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun DailyTopFiveScreen(vm:TraderViewModel){
    var view by remember{mutableStateOf<DailyTopFiveRepository.View?>(null)}
    LaunchedEffect(Unit){while(true){view=vm.dailyTopFiveSnapshot();delay(30_000L)}}
    val v=view
    val day=v?.day
    val formatter=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Asia/Kolkata"))
    fun pct(x:Double)=String.format(Locale.US,"%+.2f%%",x)
    LazyColumn(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item {
            Text("Daily Top 5 · "+(v?.date?:""),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text(v?.message?:"Reading saved research…",style=MaterialTheme.typography.bodyMedium)
            Text("Research ideas only · no automatic order or short position.",style=MaterialTheme.typography.labelMedium)
            if(day!=null){
                Text("Locked "+formatter.format(Instant.ofEpochMilli(day.lockedAtMs))+" IST · evidence through 09:00")
                Text("Source session: "+day.sourceSession+" · "+day.learning.days+" learned sessions · "+day.learning.examples+" candidate-days")
                Text("Long slots filled: "+day.picks.count{it.side==1}+"/3 · bearish: "+day.picks.count{it.side==-1}+"/2")
                if(day.picks.size<5)Text("Unfilled slots: "+(5-day.picks.size)+" · insufficient qualifying evidence")
            }
        }
        items(day?.picks.orEmpty(),key={it.symbol}){pick->
            val result=v?.outcomes?.get(pick.symbol)
            Card(Modifier.fillMaxWidth()){
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Text(pick.symbol+" · "+if(pick.side==1)"BUY / LONG IDEA" else "BEARISH / SHORT WATCH",fontWeight=FontWeight.Bold)
                    Text("Previous close reference ₹"+String.format(Locale.US,"%.2f",pick.reference)+" · score "+pct(kotlin.math.abs(pick.score)*100))
                    for(e in pick.evidence)Text(e.family+": "+e.detail,style=MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(if(result==null)"Outcome: awaiting verified session OHLC" else
                        "Outcome: "+result.state+" · "+pct(result.directionalPct)+" directional · "+pct(result.netStressPct)+" after assumed cost")
                    if(result!=null)Text("Official open ₹"+result.open+" → close ₹"+result.close,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        if(day!=null)item {
            Text("Input coverage",fontWeight=FontWeight.Bold)
            for((k,s)in day.sources)Text(k+": "+s,style=MaterialTheme.typography.bodySmall)
            Text("Score is not a calibrated probability. Missing sources are not assumed positive or negative.")
        }
    }
}
