@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.multify.traderpro.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.multify.traderpro.data.repository.PortfolioPreview
import com.multify.traderpro.data.repository.LiveNewsIntelligence
import com.multify.traderpro.engine.PortfolioLadderPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private fun portfolioFilterTitle(value:String)=when(value){
    "ALL"->"All holdings"
    "PROFIT"->"Profit"
    "LOSS"->"Loss"
    "FLAT"->"Flat"
    "UNKNOWN"->"Unknown"
    "UP"->"Up setup"
    "DOWN"->"Down setup"
    "TRAIL"->"Trail armed"
    "WAIT"->"Wait"
    "BLOCKED"->"Blocked"
    else->"All holdings"
}

@Composable
internal fun PortfolioFilterMenu(selected:String,onSelected:(String)->Unit){
    var expanded by rememberSaveable{mutableStateOf(false)}
    val options=listOf("ALL","PROFIT","LOSS","FLAT","UNKNOWN","UP","DOWN","TRAIL","WAIT","BLOCKED")
    Box {
        OutlinedButton(onClick={expanded=true},modifier=Modifier.testTag("portfolio-filter")){
            Text("Filter · "+portfolioFilterTitle(selected))
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
            options.forEach{option->
                DropdownMenuItem(
                    text={Text(portfolioFilterTitle(option))},
                    onClick={expanded=false;onSelected(option)}
                )
            }
        }
    }
}

private fun money(v:Double)=String.format(Locale.US,"₹%,.2f",v)
private fun stamp(v:Long?)=v?.let{Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Kolkata")).toLocalDateTime().toString().replace('T',' ').take(16)+" IST"}?:"Unavailable"

@Composable
internal fun LiveNewsScreen(viewModel:TraderViewModel, research: com.multify.traderpro.data.repository.EquityResearchSnapshot = com.multify.traderpro.data.repository.EquityResearchSnapshot()) {
    var snapshot by remember{mutableStateOf<LiveNewsIntelligence.Snapshot?>(null)}
    var filter by rememberSaveable{mutableStateOf("ALL")}
    LaunchedEffect(viewModel){while(true){snapshot=viewModel.liveNewsSnapshot();delay(15_000L)}}
    val s=snapshot
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{
            Text("News",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text("Exchange announcements · no automatic orders · market-hour alerts")
            Text("Last poll: "+stamp(s?.lastPollMs?.takeIf{it>0}),style=MaterialTheme.typography.labelSmall)
            Text("Coverage may be incomplete · prices are not forecasts",style=MaterialTheme.typography.labelMedium)
            DisclosureSection("feed health",initiallyExpanded=false) {
            Text(s?.sourceStatus?:"Waiting for engine",style=MaterialTheme.typography.bodySmall)
            Text("BSE source availability and issuer mapping require live validation. Missing feeds are not zero news. Reported percentages are not price forecasts.",style=MaterialTheme.typography.bodySmall)

            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                for(c in listOf("ALL","POSITIVE","NEGATIVE","MIXED"))FilterChip(selected=filter==c,onClick={filter=c},label={Text(c.lowercase().replaceFirstChar{it.uppercase()})})
            }
        }
        val rows=s?.events.orEmpty().filter{filter=="ALL"||it.liveNews?.sentiment==filter}
        if(rows.isEmpty())item{Text("No captured events in this view yet.")}
        items(rows,key={it.id}){row->
            val m=row.liveNews?:return@items
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    val color=when(m.sentiment){"POSITIVE"->MaterialTheme.colorScheme.primary;"NEGATIVE"->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant}
                    Text(row.symbol.ifBlank{"Unresolved issuer"}+" · "+m.sentiment,color=color,fontWeight=FontWeight.Bold)
                    val reference=researchEntryReference(research,row.symbol,preferPullback=m.sentiment=="POSITIVE",eventPrice=m.baseline,eventAtMs=m.baselineAtMs,eventSeenAtMs=row.firstSeenAtMs)
                    CompactTradePrices(reference.price,null,null)
                    ReferenceOutcomeLabel(research,row.symbol,m.baseline,m.baselineAtMs,maxOf(row.firstSeenAtMs,row.publishedAtMs),when(m.sentiment){"POSITIVE"->1;"NEGATIVE"->-1;else->null})
                    SessionMoveLabel(research,row.symbol)
                    Text(reference.source+" · news watch, not a BUY",style=MaterialTheme.typography.labelSmall)
                    Text(row.headline,style=MaterialTheme.typography.bodySmall,maxLines=2)
            DisclosureSection("details",initiallyExpanded=false) {
                    Text(row.source+" · "+stamp(row.publishedAtMs),style=MaterialTheme.typography.labelSmall)
                    Text(row.category+" · "+m.evidence.ifBlank{"No clear directional evidence"},style=MaterialTheme.typography.bodySmall)
                    if(m.reportedPercentages.isNotEmpty())Text("Reported percentages: "+m.reportedPercentages.joinToString{String.format(Locale.US,"%.2f%%",it)},style=MaterialTheme.typography.bodySmall)
                    Text("Catalysts 1h / 3h / 5h: "+m.cluster1h+" / "+m.cluster3h+" / "+m.cluster5h,style=MaterialTheme.typography.bodySmall)
                    Text("Sampled response 15/30/60m: "+listOf(m.outcome15Pct,m.outcome30Pct,m.outcome60Pct).joinToString(" / "){it?.let{String.format(Locale.US,"%+.2f%%",it)}?:"—"},style=MaterialTheme.typography.labelSmall)
                    Text("Post-knowledge wire samples 5/15/30/60m: "+listOf(m.directOutcome5Pct,m.directOutcome15Pct,m.directOutcome30Pct,m.directOutcome60Pct).joinToString(" / "){it?.let{String.format(Locale.US,"%+.2f%%",it)}?:"—"}+" · sampled, not fills",style=MaterialTheme.typography.labelSmall)
                    Text(row.url,style=MaterialTheme.typography.labelSmall,maxLines=2)
            }

                }
            }
        }
        item{
            Text("Prior-session learning",style=MaterialTheme.typography.titleMedium)
            DisclosureSection("learning outcomes",initiallyExpanded=false) {
            Text("Sampled 60m direction · one stock/category/day · missing labels excluded · no automatic model promotion",style=MaterialTheme.typography.bodySmall)
            for(p in s?.patterns.orEmpty().take(20))Text(p.key+": "+p.correct+"/"+p.samples+" correct direction · "+p.days+" days")
            if(s?.patterns.orEmpty().isEmpty())Text("Learning · no matured prior-session cohorts")
            }

        }
    }
}

@Composable
internal fun PortfolioIntelligenceScreen(viewModel:TraderViewModel,
    positions: List<com.multify.traderpro.data.network.PositionDto> = emptyList(),
    research: com.multify.traderpro.data.repository.EquityResearchSnapshot = com.multify.traderpro.data.repository.EquityResearchSnapshot()){
    var step by rememberSaveable{mutableStateOf("")}
    var saved by remember{mutableStateOf(false)}
    var filter by rememberSaveable{mutableStateOf("ALL")}
    var preview by remember{mutableStateOf<com.multify.traderpro.data.repository.PortfolioShadowResearch.Snapshot?>(null)}
    val scope=rememberCoroutineScope()
    var inventoryMessage by remember{mutableStateOf("")}
    var inventoryBusy by remember{mutableStateOf(false)}
    LaunchedEffect(viewModel){while(true){
        val s=viewModel.portfolioShadowSnapshot()
        preview=s
        if(step.isBlank())step=s.budget.toString()
        delay(30_000L)
    }}
    val amount=step.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{
            Text("Portfolio intelligence",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text("Alpha broker holdings and app-managed positions",fontWeight=FontWeight.Bold)
            Text("Holdings and positions are broker-backed snapshots. Proposed averaging, profit and protection levels below are estimates; they do not place orders or change broker GTTs.")
            Text("Averaging estimate budget "+(preview?.budget?.let{money(it)}?:"Unavailable"),style=MaterialTheme.typography.titleMedium)
            DisclosureSection("averaging estimate budget",initiallyExpanded=false) {
            OutlinedTextField(value=step,onValueChange={step=it;saved=false},label={Text("Maximum per averaging step (₹)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
            Text("Same estimate budget for upward and downward setups. 0.5% illustrative fee reserve; available cash and portfolio caps are not verified here.")
            Button(onClick={scope.launch{saved=viewModel.savePortfolioStepBudget(amount?:0.0)}},enabled=amount!=null,modifier=Modifier.fillMaxWidth()){Text(if(saved)"Saved" else "Save shared budget")}

            }
            Text("Cached Alpha inventory: "+stamp(preview?.inventoryAt),style=MaterialTheme.typography.labelSmall)
            if(preview?.inventoryAt==null) Text("Authenticate Alpha in Settings, then refresh inventory. Missing inventory is not zero holdings.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={scope.launch{inventoryBusy=true; try { inventoryMessage=viewModel.refreshPortfolioInventory(); preview=viewModel.portfolioShadowSnapshot() } finally { inventoryBusy=false }}},enabled=!inventoryBusy){Text(if(inventoryBusy)"Refreshing…" else "Refresh Alpha holdings")}
            if(inventoryMessage.isNotBlank())Text(inventoryMessage,style=MaterialTheme.typography.labelSmall)
            Text("UP/DOWN are proposed averaging setups, not executed orders or profit/loss.",style=MaterialTheme.typography.bodySmall)
            DisclosureSection("calculation methodology",initiallyExpanded=false) {
            Text("Daily EMA20/50 and ATR use unadjusted EOD data. Sweep samples are not closed 5m/15m candles. Averaging estimates do not authorize BUYs.")
            Text("Illustrative profit milestones +10% steps; 33% remaining. After observed +20%: peak minus 5/8/10 points, non-loosening. Adoption skips earlier milestones.")

            }
            PortfolioFilterMenu(selected=filter,onSelected={filter=it})
        }
        if (positions.isNotEmpty()) item {
            Text("App-managed positions · broker protection", style=MaterialTheme.typography.titleMedium, fontWeight=FontWeight.Bold)
            positions.forEach { position ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { PositionRow(position,research) } }
            }
        }
        item { Text("Alpha holdings · cached broker inventory",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
        val allRows=preview?.rows.orEmpty()
        fun mark(r:com.multify.traderpro.data.repository.PortfolioShadowResearch.Row):Double? = r.holding.price ?: research.entryEodCloses[r.holding.symbol]
        val rows=allRows.filter{filter=="ALL"||it.candidate.kind.startsWith(filter)||(filter=="TRAIL"&&it.state?.armed==true)||com.multify.traderpro.engine.SectionDailyOutcomePolicy.pnlClass(it.holding.average,mark(it))==filter}
        if(rows.isEmpty())item{Text(if(preview?.inventoryAt==null)"Alpha inventory unavailable." else if(allRows.isEmpty())"No holdings in the last Alpha snapshot." else "No matches · ${allRows.size} cached holdings. Select ALL, WAIT or BLOCKED to inspect them.")}
        items(rows,key={it.holding.isin.ifBlank{it.holding.symbol}}){r->
            val h=r.holding;val s=r.state
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(h.symbol,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    CompactTradePrices(h.average, null, null)
                    val mark=mark(r)
                    val gross=com.multify.traderpro.engine.SectionDailyOutcomePolicy.move(h.average,mark)
                    Text("Gross holding return: "+(gross?.let{String.format(Locale.US,"%+.2f%%",it)}?:"unavailable")+" · "+(if(h.price!=null)stamp(h.priceAtMs) else "EOD "+research.latestDay),style=MaterialTheme.typography.bodySmall)
                    SessionMoveLabel(research,h.symbol)
                    Text(r.candidate.kind.replace("_RESEARCH"," · proposed averaging")+" · "+r.candidate.reason,style=MaterialTheme.typography.labelSmall)
                    if(r.candidate.kind in setOf("UP_RESEARCH","DOWN_RESEARCH")&&r.candidate.quantity==0)Text("Setup observed · no estimated quantity within budget",style=MaterialTheme.typography.labelSmall)
                    if(s?.changed==true)Text("Actual holding changed; reconciliation required.",color=MaterialTheme.colorScheme.error)
            DisclosureSection("details",initiallyExpanded=false) {
                    Text("Actual shares "+h.quantity+" · free "+h.free+" · T1 "+h.t1)
                    Text("Observed price "+(h.price?.let{money(it)}?:"unavailable")+" · "+stamp(h.priceAtMs))
                    if(r.candidate.quantity>0)Text("Estimated addition "+r.candidate.quantity+" shares · no order placed")
                    r.trend?.let{Text("Daily bars "+it.count+" · EMA20 "+money(it.ema20)+" · EMA50 "+money(it.ema50)+" · ATR "+money(it.atr))}
                    if(s!=null){
                        Text("Illustrative ladder · no broker orders",fontWeight=FontWeight.Bold)
                        Text("Estimated shares remaining "+s.paperRemaining+" · observed peak "+money(s.peak))
                        Text("Next proposed profit milestone "+money(s.reference*(1+s.nextProfit/100.0)))
                        Text("Initial research zones: upward "+money(s.reference*1.05)+" · downward "+listOf(.90,.80,.70).joinToString{money(s.reference*it)})
                        com.multify.traderpro.engine.PortfolioShadowPolicy.levels(s).forEachIndexed{i,v->
                            Text("Proposed protective level "+(i+1)+" · "+money(v)+if(i<s.stages)" · sampled touch" else " · waiting")
                        }
                        for(ev in s.events.takeLast(5).reversed())Text(ev.kind.removePrefix("PAPER_").replace('_',' ')+" · "+ev.paperQuantity+" estimated shares · no fill · observed "+money(ev.observed)+" · "+stamp(ev.at),style=MaterialTheme.typography.labelSmall)
                    }
            }

                }
            }
        }
    }
}
