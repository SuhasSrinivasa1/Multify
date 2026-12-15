package com.multify.traderpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multify.traderpro.data.repository.EquityResearchSnapshot
import com.multify.traderpro.engine.SectionDailyOutcomePolicy as P
import java.util.Locale

private fun pct(v:Double)=String.format(Locale.US,"%+.2f%%",v)

@Composable
internal fun SessionMoveLabel(research:EquityResearchSnapshot,symbol:String){
    val day=research.sessionBars.keys.maxOrNull()
    val ret=day?.let{P.sessionMove(research.sessionBars[it]?.get(symbol))}
    Text(if(ret==null)"Session move · EOD data unavailable" else
        "$day · "+when{ret>0->"UP ";ret<0->"DOWN ";else->"FLAT "}+pct(ret)+" · open → close",
        color=when{ret==null->MaterialTheme.colorScheme.onSurfaceVariant;ret>0->MaterialTheme.colorScheme.primary;ret<0->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant},
        style=MaterialTheme.typography.labelMedium)
}

@Composable
internal fun ReferenceOutcomeLabel(research:EquityResearchSnapshot,symbol:String,reference:Double?,at:Long?,notBefore:Long?=null,direction:Int?=1){
    val day=P.signalDay(at)
    val ret=day?.let{P.referenceMove(research.sessionBars[it]?.get(symbol),reference,at,notBefore)}
    val aligned=if(direction!=null&&ret!=null)ret*direction else null
    val status=when{aligned==null->"PRICE MOVE";aligned>0->"WIN";aligned<0->"LOSS";else->"FLAT"}
    Text(if(ret==null)"Signal → EOD · WAIT / no verified observation" else "$day · $status ${pct(ret)} · signal reference → close",
        style=MaterialTheme.typography.labelMedium,color=when{aligned==null->MaterialTheme.colorScheme.onSurfaceVariant;aligned>0->MaterialTheme.colorScheme.primary;aligned<0->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant})
}

@Composable
internal fun SectionWatchLabel(research:EquityResearchSnapshot,section:String,symbol:String){
    val rows=research.sectionResults.filter{it.watch.section==section&&it.watch.symbol==symbol}
    val last=rows.maxByOrNull{it.watch.capturedAt}
    val completed=rows.filter{it.state!="WAIT"}.maxByOrNull{it.watch.capturedAt}
    if(last==null){Text("Benchmark · WAIT / not captured",style=MaterialTheme.typography.labelSmall);return}
    if(last.state=="WAIT")Text("Watch ${last.watch.anchorDay} · WAIT for saved session result",style=MaterialTheme.typography.labelSmall)
    if(completed!=null){
        val ret=completed.pct
        val aligned=ret?.times(completed.watch.side)
        val status=when{
            completed.state=="REACHED"->"REACHED · sampled daily range, not a fill"
            completed.state=="GAPPED_BELOW_REVIEW"->"BELOW REFERENCE · reassess"
            completed.state=="WINDOW_COMPLETE_NOT_REACHED"->"COMPLETE · not reached in 3 saved sessions"
            aligned==null->completed.state
            aligned>0->"WIN (direction) · ${pct(ret!!)}"
            aligned<0->"LOSS (direction) · ${pct(ret!!)}"
            else->"FLAT"
        }
        Text("${completed.day} · $status",style=MaterialTheme.typography.labelMedium,
            color=when{aligned!=null&&aligned>0->MaterialTheme.colorScheme.primary;aligned!=null&&aligned<0->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant})
    }
}

private data class Tally(val section:String,val up:Int,val down:Int,val flat:Int,val wins:Int,val losses:Int,val waiting:Int,val days:Int,val reached:Int,val finished:Int,val observed:Int)

@Composable
internal fun SectionResultsSummary(state:TraderUiState,viewModel:TraderViewModel){
    var status by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val research=state.equityResearch
    val days=research.sessionBars.keys.sortedDescending()
    var period by rememberSaveable{mutableStateOf("LATEST")}
    val selected=days.firstOrNull()
    val all=research.sectionResults
    val rows=remember(all,period,selected){all.filter{period=="ROLLING"||it.day==selected||(it.state=="WAIT"&&(selected==null||it.watch.anchorDay<=selected))}
        .sortedBy{it.watch.capturedAt}
        .distinctBy{listOf(it.watch.section,it.watch.symbol,it.day?:it.watch.anchorDay,it.watch.mode,if(it.state=="WAIT")"PENDING" else "RESOLVED")}}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Section results",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text("Latest imported NSE EOD: ${selected?:"unavailable"}. Win/loss here means price direction, not realized P&L or target-before-stop.",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=period=="LATEST",onClick={period="LATEST"},label={Text("Latest EOD")})
                FilterChip(selected=period=="ROLLING",onClick={period="ROLLING"},label={Text("Recent 45 days")})
            }
            OutlinedButton(onClick={scope.launch{busy=true;try{status=viewModel.refreshSectionResults()}finally{busy=false}}},enabled=!busy){Text(if(busy)"Updating local evidence…" else "Refresh local results")}
            if(status.isNotBlank())Text(status,style=MaterialTheme.typography.labelSmall)
            Text("First captured stock/section/day; repeated cohorts deduplicated per outcome date. Missing samples remain WAIT. Sections overlap; no combined unique-trade total.",style=MaterialTheme.typography.labelSmall)
            if(rows.isEmpty())Text("No benchmark cohort captured yet. Historical data must be imported and future observations must mature.",style=MaterialTheme.typography.bodyMedium)
            for(mode in listOf("NEXT_SESSION","SIGNAL_CLOSE","SWING_TOUCH","SWING_OBSERVED_3","SWING_OBSERVED_5","SWING_OBSERVED_10","SWING_OBSERVED_20")){
                val group=rows.filter{it.watch.mode==mode}.groupBy{it.watch.section}
                if(group.isEmpty())continue
                HorizontalDivider()
                Text(when(mode){"NEXT_SESSION"->"Next saved session · open to close";"SIGNAL_CLOSE"->"Observed signal reference → same-day close";"SWING_TOUCH"->"Swing pullback · up to 3 saved sessions";else->"Observed swing zone → "+P.forwardHorizon(mode)+" future session close (not a fill)"},fontWeight=FontWeight.Bold)
                val tallies=group.map{(section,r)->
                    val known=r.filter{it.pct!=null}
                    Tally(section,known.count{it.pct!!>0},known.count{it.pct!!<0},known.count{it.pct==0.0},
                        known.count{it.pct!!*it.watch.side>0},known.count{it.pct!!*it.watch.side<0},
                        r.count{it.state=="WAIT"},r.mapNotNull{it.day}.distinct().size,
                        r.count{it.state=="REACHED"},r.count{it.state!="WAIT"},known.size)
                }.sortedWith(compareByDescending<Tally>{if(it.observed>0)it.wins.toDouble()/it.observed else -1.0}.thenByDescending{it.observed}.thenBy{it.section})
                for(t in tallies){
                    Text(t.section,fontWeight=FontWeight.SemiBold)
                    if(mode=="SWING_TOUCH")Text("Reached ${t.reached}/${t.finished} completed windows · wait ${t.waiting} · ${t.days} outcome days",style=MaterialTheme.typography.bodySmall)
                    else Text("Win ${t.wins} · loss ${t.losses} · flat ${t.flat} · wait ${t.waiting} · "+(if(t.observed>0)String.format(Locale.US,"%.1f%% aligned",100.0*t.wins/t.observed) else "no outcome")+" · ${t.days} days",
                        style=MaterialTheme.typography.bodySmall)
                    if(mode!="SWING_TOUCH")Text("Stock rose ${t.up} · fell ${t.down} · observed ${t.observed}"+if(t.days<20||t.observed<100)" · learning only" else " · review required",style=MaterialTheme.typography.labelSmall)
                }
            }
            Text("No automatic promotion. Signal-to-close windows vary by time of day; do not compare these directly with next-session or swing outcomes. SELL direction wins when price falls; no simulated short sale.",style=MaterialTheme.typography.labelSmall)
        }
    }
}
