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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun CandleResearchScreen(vm:TraderViewModel){
    var data by remember { mutableStateOf<CandleResearchStore.Snapshot?>(null) }
    var health by remember { mutableStateOf("Waiting for worker status") }
    var filter by remember { mutableStateOf("All") }
    var catalog by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf("All retained") }
    var showHistory by remember { mutableStateOf(false) }
    LaunchedEffect(Unit){while(true){
        val result=withContext(Dispatchers.IO){vm.candleResearchSnapshot() to vm.candleResearchStatus()}
        data=result.first;health=result.second;delay(15_000L)
    }}
    fun fmt(x:Double)=String.format(Locale.US,"%.2f",x)
    fun mins(x:Long)=String.format(Locale.US,"%.1f",x/60_000.0)
    val s=data
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{
            Text("Independent Candle Intelligence",style=MaterialTheme.typography.titleLarge)
            Text("Research only · no BUY/SELL authority · no Fixed scoring or execution dependency")
            Text(health,style=MaterialTheme.typography.bodySmall)
            Text("Single Alpha · independently ranked shared 15m candles; 5m fetched only with spare capacity.",style=MaterialTheme.typography.labelSmall)
            DisclosureSection("Data and methodology",initiallyExpanded=false) {
            Text("One directional watch per symbol per 60-minute research episode. Weak or conflicting evidence produces no watch. Direction votes use prior trend, VWAP, RSI, MACD and available companion trend. No additional API calls. The thresholds are unvalidated research heuristics.")
            Text("74 directional research rules. Full NSE LTP rotation selects candidates independently; one Alpha 5m history call per 12 minutes (maximum 8/day) feeds both 5m and locally aggregated completed 15m analysis.")
            Text("Underlying full-market LTP and already-paid completed 15m bars may be shared. Fixed recommendation, factor score and rank are not discovery inputs. Coverage is limited to available raw bars. Spread/order-book liquidity is not inferred from LTP. The remaining gap-heavy/low-frequency book patterns are deferred rather than falsely labelled as validated.")
            Text("Latest evaluation: "+(s?.evaluatedSymbols?:0)+" distinct symbols.")
            Text("Historical cache: "+(s?.cachedSymbols?:0)+" / "+(s?.universeSymbols?:0)+" NSE symbols have retained bars (not necessarily current or complete). Nightly rotation 18:00–22:00 IST, up to 60 attempts, 2-minute spacing.")
            val overlap=s?.fixedOverlapRatePct
            Text("Fixed publication overlap in preceding 5 minutes: "+(overlap?.let{fmt(it)+"%"}?:"not established")+
                " · "+(s?.fixedOverlapCount?:0)+" / "+(s?.independentSignalCount?:0)+
                " independent Candle pattern events. Diagnostic annotation only; not a Pearson correlation.")
            Text("Long-direction agreement among overlapping events: "+
                (s?.fixedDirectionalAgreementPct?.let{fmt(it)+"%"}?:"not established"))
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("All","Long","Short").forEach{f->FilterChip(selected=filter==f,onClick={filter=f},label={Text(f)})}
            }
            TextButton(onClick={catalog=!catalog}){Text(if(catalog)"Hide pattern library" else "Show 74-rule pattern library")}
        }
        if(catalog)items(s?.catalog.orEmpty()){spec->Text(spec.bull+" / "+spec.bear)}
        item{
            Text(if(showHistory)"Latest selected research episode per stock" else "Active single-direction watches",style=MaterialTheme.typography.titleMedium)
            TextButton(onClick={showHistory=!showHistory}){Text(if(showHistory)"Show active watches" else "Show selected history")}
            val traces=s?.directionTraces.orEmpty()
            val latest=traces.takeLast(30)
            if(latest.isNotEmpty())Text("Recent decisions: "+latest.groupingBy{it.reason}.eachCount().entries.joinToString(" · "){it.key.replace('_',' ')+": "+it.value},style=MaterialTheme.typography.labelSmall)
            Text("Earlier two-sided records are retained for export, not mixed into current watches or results.",style=MaterialTheme.typography.labelSmall)
        }
        val selected=s?.rows.orEmpty().filter{it.match.logicVersion==com.multify.traderpro.engine.CandleOneSidePolicy.VERSION}
            .sortedByDescending{it.detectedAtMs}.distinctBy{it.symbol.uppercase(Locale.US)}
        val rows=selected.filter{(showHistory||it.status in setOf("WATCH_TRIGGER","TRIGGERED"))&&
            (filter=="All"||(filter=="Long"&&it.match.side==1)||(filter=="Short"&&it.match.side==-1))}.take(150)
        if(rows.isEmpty())item{Text("No eligible single-direction watch. Weak, missing or conflicting evidence is not a signal.")}
        items(rows,key={it.id}){row->
            val m=row.match
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(row.symbol+" · "+(if(m.side==1)"LONG" else "SHORT")+" · "+row.minutes+"m",style=MaterialTheme.typography.titleMedium)
                Text(m.pattern+" · "+row.status.replace('_',' ')+" · Research only")
                row.directionScore?.let{Text("Directional evidence margin: "+it+" · heuristic, not probability",style=MaterialTheme.typography.labelSmall)}
                DisclosureSection("Pattern evidence",initiallyExpanded=false) {
                Text(m.patternFamily+" · "+m.logicVersion)
                row.directionEvidence?.let{Text("Direction votes: "+it)}
                m.historicalContext?.let{h->
                    Text("Complete prior sessions "+h.completeSessions+" · 5/10/20-session returns "+listOf(h.return5Pct,h.return10Pct,h.return20Pct).joinToString(" / "){it?.let{v->fmt(v)+"%"}?:"N/A"})
                    Text("RSI14 "+(h.rsi14?.let{fmt(it)}?:"N/A")+" · slope "+(h.rsiSlope?.let{fmt(it)}?:"N/A")+" · MACD histogram "+(h.macdHistogram?.let{fmt(it)}?:"N/A")+" · slope "+(h.macdHistogramSlope?.let{fmt(it)}?:"N/A"))
                    Text("Day-high distance "+(h.dayHighDistancePct?.let{fmt(it)+"%"}?:"N/A")+" · minutes to close "+h.minutesToClose+" · research context only")
                }
                Text("Entry ₹"+fmt(m.entry)+"   Target ₹"+fmt(m.target)+"   Stop ₹"+fmt(m.stop))
                Text("Body "+fmt(m.bodyPct)+"% · upper wick "+fmt(m.upperWickPct)+"% · lower wick "+fmt(m.lowerWickPct)+"%")
                Text("Prior trend "+m.trendRegime+" · companion timeframe "+m.companionTrend+" · "+m.multiTimeframeAgreement)
                Text("Bar volume / baseline "+(m.relativeVolume?.let{fmt(it)+"x"}?:"unknown")+
                    " · "+m.volumeBaseline)
                Text("VWAP distance "+(m.vwapDistanceAtr?.let{fmt(it)+" ATR"}?:"unknown")+
                    " · support distance "+(m.supportDistanceAtr?.let{fmt(it)+" ATR"}?:"unknown")+
                    " · resistance distance "+(m.resistanceDistanceAtr?.let{fmt(it)+" ATR"}?:"unknown"))
                Text("Market breadth "+(m.marketBreadthPct?.let{fmt(it)+"%"}?:"unknown")+
                    " · regime "+m.marketRegime+" · ATR "+fmt(m.atr))
                Text("Research quality "+(m.qualityScore?.let{it.toString()+"/10"}?:"incomplete")+
                    " pre-trigger heuristic /10 (maximum 9 before trigger), not a probability · "+m.qualityComponents)
                Text(m.context)
                Text("Discovery "+m.discoverySource+" · Fixed overlap "+
                    (if(m.discoverySource!="CANDLE_FULL_NSE_LTP_ROTATION")"NOT MEASURED" else if(m.fixedOverlap)"YES" else "NO")+
                    " (annotation only)")
                Text("Observed "+Instant.ofEpochMilli(row.detectedAtMs).atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("dd MMM HH:mm:ss"))+" IST")
                Text("Reference "+Instant.ofEpochMilli(row.referenceAtMs).atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("HH:mm:ss"))+" IST · client receipt, not verified exchange tick age")
                Text("Research R:R 1.5:1 · not tick-rounded executable prices")
                if(row.enteredAtMs!=null)Text("Entry delay "+(row.timeToEntryMs?.let{mins(it)+" min"}?:"unknown")+
                    " · exit delay "+(row.timeToExitMs?.let{mins(it)+" min"}?:"pending"))
                Text("Conservative sampled MFE "+(row.mfePct?.let{fmt(it)+"%"}?:"not observed")+
                    " · MAE "+(row.maePct?.let{fmt(it)+"%"}?:"not observed"))
                }
                row.netPct?.let{Text((if(it>0)"SIMULATED WIN " else if(it<0)"SIMULATED LOSS " else "BREAKEVEN ")+fmt(it)+"% net (0.30% assumed costs)")}
            }}
        }
        item{
            Text("Learning evidence by pattern · current logic only",style=MaterialTheme.typography.titleMedium)
            Text("Bayesian-smoothed win rate uses a Beta(1,1) prior; 95% Wilson interval shows uncertainty. Minimum 30 resolved events across 10 independent sessions is required before walk-forward review. No automatic rule promotion.")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("Today","Week","All retained").forEach{f->FilterChip(selected=period==f,onClick={period=f},label={Text(f)})}
            }
        }
        val stats=when(period){"Today"->s?.todayStats;"Week"->s?.weekStats;else->s?.stats}
        val total=when(period){"Today"->s?.todayOverall;"Week"->s?.weekOverall;else->s?.overall}
        if(total!=null)item{
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text("Simulated outcomes · "+total.events+" setups",style=MaterialTheme.typography.titleMedium)
                Text("Wins "+total.wins+" / losses "+total.losses+" / breakeven "+total.breakeven+
                    " · raw win rate "+(total.resolvedWinRatePct?.let{fmt(it)+"%"}?:"not established"))
                Text("Posterior win rate "+(total.posteriorWinRatePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · 95% Wilson "+(total.winRateLower95Pct?.let{fmt(it)+"%"}?:"N/A")+
                    "–"+(total.winRateUpper95Pct?.let{fmt(it)+"%"}?:"N/A"))
                Text("Target-first "+total.target+" / stop-first "+total.stop+" · pending "+total.pending)
                Text("No entry / invalidated "+total.noEntry+" · ambiguous "+total.ambiguous+" · censored "+total.censored)
                Text("Median MFE "+(total.medianMfePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · median MAE "+(total.medianMaePct?.let{fmt(it)+"%"}?:"N/A"))
                Text("Winning returns +"+fmt(total.winningReturnSumPct)+" pp · losing returns "+fmt(total.losingReturnSumPct)+" pp")
                Text("Sum of event returns, not portfolio P&L. 0.30% assumed costs per resolved event. "+total.evidenceState)
            }}
        }
        items(stats.orEmpty()){v->
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(v.pattern+" · "+v.minutes+"m · "+v.events+" events · "+v.independentSessions+" sessions",style=MaterialTheme.typography.titleSmall)
                Text(v.wins.toString()+" wins / "+v.losses+" losses · "+v.target+" target / "+v.stop+" stop · "+
                    "pending "+v.pending+" / no entry "+v.noEntry+" / ambiguous "+v.ambiguous+" / censored "+v.censored)
                Text("Raw win "+(v.resolvedWinRatePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · posterior "+(v.posteriorWinRatePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · 95% CI "+(v.winRateLower95Pct?.let{fmt(it)+"%"}?:"N/A")+
                    "–"+(v.winRateUpper95Pct?.let{fmt(it)+"%"}?:"N/A"))
                Text("Mean net "+(v.meanNetPct?.let{fmt(it)+"%"}?:"N/A")+
                    " · median MFE "+(v.medianMfePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · median MAE "+(v.medianMaePct?.let{fmt(it)+"%"}?:"N/A")+
                    " · distinct symbols "+v.distinctSymbols+" · "+v.evidenceState)
            }}
        }
        item{Text("Context-conditioned learning",style=MaterialTheme.typography.titleMedium)}
        item{Text("Pattern × timeframe × prior trend × market breadth regime × volume bucket. Small groups remain descriptive; no thresholds are auto-tuned.")}
        items(s?.contextStats.orEmpty().take(40)){v->
            Text(v.pattern+" · "+v.minutes+"m · "+v.trendRegime+" · "+v.marketRegime+" · volume "+v.volumeBucket+
                " · "+v.resolved+"/"+v.events+" resolved · "+v.wins+" wins / "+v.losses+" losses · "+
                (v.posteriorWinRatePct?.let{fmt(it)+"% posterior"}?:"N/A")+
                " · "+(v.winRateLower95Pct?.let{fmt(it)+"%"}?:"N/A")+"–"+
                (v.winRateUpper95Pct?.let{fmt(it)+"%"}?:"N/A")+" · "+v.independentSessions+" sessions · "+v.evidenceState)
        }
    }
}
