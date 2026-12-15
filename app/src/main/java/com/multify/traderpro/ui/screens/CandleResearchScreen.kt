package com.multify.traderpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.multify.traderpro.data.repository.CandleResearchStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable internal fun CandleResearchScreen(vm:TraderViewModel){
    var data by remember { mutableStateOf<CandleResearchStore.Snapshot?>(null) }
    var filter by remember { mutableStateOf("All") }
    var catalog by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf("All retained") }
    LaunchedEffect(Unit){while(true){data=vm.candleResearchSnapshot();delay(15_000L)}}
    fun fmt(x:Double)=String.format(Locale.US,"%.2f",x)
    val s=data
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{
            Text("Candle pattern master",style=MaterialTheme.typography.titleLarge)
            Text("Research only · conditional entries · no BUY or SELL authority")
            Text("50 geometric directional rules. NSE detailed candidates only; 5m when sampled. No BSE, 1m or 3m live coverage claimed.")
            Text("Latest evaluation: "+(s?.evaluatedSymbols?:0)+" distinct symbols. Full-market LTP is not OHLC.")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("All","Long","Short").forEach{f->FilterChip(selected=filter==f,onClick={filter=f},label={Text(f)})}
            }
            TextButton(onClick={catalog=!catalog}){Text(if(catalog)"Hide pattern library" else "Show 50-pattern library")}
        }
        if(catalog)items(s?.catalog.orEmpty()){spec->Text(spec.bull+" / "+spec.bear)}
        item{Text("Observed setups",style=MaterialTheme.typography.titleMedium)}
        val rows=s?.rows.orEmpty().filter{filter=="All"||(filter=="Long"&&it.match.side==1)||(filter=="Short"&&it.match.side==-1)}.take(150)
        if(rows.isEmpty())item{Text("No eligible completed-bar setups recorded yet. Missing data is not a signal.")}
        items(rows,key={it.id}){row->
            val m=row.match
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(row.symbol+" · "+(if(m.side==1)"LONG" else "SHORT")+" · "+row.minutes+"m",style=MaterialTheme.typography.titleMedium)
                Text(m.pattern+" · "+row.status)
                Text("Entry ₹"+fmt(m.entry)+"   Target ₹"+fmt(m.target)+"   Stop ₹"+fmt(m.stop))
                Text("Body "+fmt(m.bodyPct)+"% · upper wick "+fmt(m.upperWickPct)+"% · lower wick "+fmt(m.lowerWickPct)+"%")
                Text(m.context+" · RVOL "+(m.relativeVolume?.let{fmt(it)}?:"unknown"))
                Text("Observed "+Instant.ofEpochMilli(row.detectedAtMs).atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("dd MMM HH:mm:ss"))+" IST")
                Text("Quote reference "+Instant.ofEpochMilli(row.referenceAtMs).atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("HH:mm:ss"))+" IST · not a fresh execution quote")
                Text("Research R:R 1.5:1 · not tick-rounded executable prices")
                row.netPct?.let{Text((if(it>0)"SIMULATED WIN " else if(it<0)"SIMULATED LOSS " else "BREAKEVEN ")+fmt(it)+"% net (0.30% assumed costs)")}
            }}
        }
        item{
            Text("Learning evidence by pattern",style=MaterialTheme.typography.titleMedium)
            Text("Automatically recomputed from retained observations. Unresolved/ambiguous events are not losses. No automatic rule promotion.")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("Today","Week","All retained").forEach{f->FilterChip(selected=period==f,onClick={period=f},label={Text(f)})}
            }
        }
        val stats=when(period){"Today"->s?.todayStats;"Week"->s?.weekStats;else->s?.stats}
        val total=when(period){"Today"->s?.todayOverall;"Week"->s?.weekOverall;else->s?.overall}
        if(total!=null)item{
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                Text("Simulated outcomes · "+total.events+" setups",style=MaterialTheme.typography.titleMedium)
                Text("Wins "+total.wins+" / losses "+total.losses+" / breakeven "+total.breakeven+
                    " · win rate "+(total.resolvedWinRatePct?.let{fmt(it)+"%"}?:"not established"))
                Text("Target-first "+total.target+" / stop-first "+total.stop+" · pending "+total.pending)
                Text("No entry observed "+total.noEntry+" · ambiguous "+total.ambiguous+" · censored "+total.censored)
                Text("Winning returns +"+fmt(total.winningReturnSumPct)+" pp · losing returns "+fmt(total.losingReturnSumPct)+" pp")
                Text("Sum of event returns, not portfolio P&L. 0.30% assumed costs per resolved event.")
            }}
        }
        items(stats.orEmpty()){v->Text(v.pattern+" · "+v.minutes+"m · "+v.independentSessions+" sessions · "+v.events+
            " setups · "+v.wins+" wins / "+v.losses+" losses · "+v.target+" target / "+v.stop+" stop · "+
            "pending "+v.pending+" / no entry "+v.noEntry+" / ambiguous "+v.ambiguous+" / censored "+v.censored+
            " · win rate "+(v.resolvedWinRatePct?.let{fmt(it)+"%"}?:"N/A")+" · mean resolved net "+
            (v.meanNetPct?.let{fmt(it)+"%"}?:"unavailable"))}
    }
}
