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
private fun PortfolioFilter(label:String,value:String,choices:List<String>,onSelect:(String)->Unit,modifier:Modifier=Modifier){
    var expanded by remember{mutableStateOf(false)}
    Box(modifier){
        OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()){
            Text(label+": "+value.lowercase().replaceFirstChar{it.uppercase()})
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
            choices.forEach{choice->DropdownMenuItem(text={Text(choice)},onClick={onSelect(choice);expanded=false})}
        }
    }
}

@Composable
internal fun PortfolioIntelligenceScreen(viewModel:TraderViewModel,
    positions: List<com.multify.traderpro.data.network.PositionDto> = emptyList(),
    research: com.multify.traderpro.data.repository.EquityResearchSnapshot = com.multify.traderpro.data.repository.EquityResearchSnapshot()){
    val policy=com.multify.traderpro.engine.PortfolioShadowPolicy
    var step by rememberSaveable{mutableStateOf("")}
    var saved by remember{mutableStateOf(false)}
    var returns by rememberSaveable{mutableStateOf("ALL")}
    var signal by rememberSaveable{mutableStateOf("ALL")}
    var preview by remember{mutableStateOf<com.multify.traderpro.data.repository.PortfolioShadowResearch.Snapshot?>(null)}
    val scope=rememberCoroutineScope()
    var inventoryMessage by remember{mutableStateOf("")}
    var inventoryBusy by remember{mutableStateOf(false)}
    var reconcileSymbol by remember{mutableStateOf<String?>(null)}
    LaunchedEffect(viewModel){while(true){
        val s=viewModel.portfolioShadowSnapshot()
        preview=s
        if(step.isBlank())step=s.budget.toString()
        delay(30_000L)
    }}
    val amount=step.toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0}
    val allRows=preview?.rows.orEmpty()
    fun mark(r:com.multify.traderpro.data.repository.PortfolioShadowResearch.Row)=r.mark?:research.entryEodCloses[r.holding.symbol]
    val priced=allRows.filter{mark(it)!=null}
    val invested=priced.sumOf{it.holding.average*it.holding.quantity}
    val value=priced.sumOf{(mark(it)?:0.0)*it.holding.quantity}
    val rows=allRows.filter{r->
        (returns=="ALL"||com.multify.traderpro.engine.SectionDailyOutcomePolicy.pnlClass(r.holding.average,mark(r))==returns)&&
        (signal=="ALL"||r.candidate.kind.startsWith(signal)||(signal=="TRAIL"&&r.state?.armed==true))
    }.sortedWith(compareByDescending<com.multify.traderpro.data.repository.PortfolioShadowResearch.Row>{it.state?.armed==true}.thenBy{it.holding.symbol})
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{
            Text("Holdings · "+allRows.size+" · research only",fontWeight=FontWeight.Bold)
            if(priced.isNotEmpty()) {
                Text("Marked value "+money(value)+" · "+String.format(Locale.US,"%+.2f%%",if(invested>0)(value/invested-1)*100 else 0.0),style=MaterialTheme.typography.titleMedium)
                Text("Cost "+money(invested)+" · "+priced.size+"/"+allRows.size+" priced · mixed timestamps",style=MaterialTheme.typography.labelSmall)
            }
            Text("Inventory "+stamp(preview?.inventoryAt),style=MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                PortfolioFilter("Return",returns,listOf("ALL","PROFIT","LOSS","FLAT","UNKNOWN"),{returns=it},Modifier.weight(1f))
                PortfolioFilter("Signal",signal,listOf("ALL","UP","DOWN","TRAIL","WAIT","BLOCKED"),{signal=it},Modifier.weight(1f))
            }
            DisclosureSection("budget & data",initiallyExpanded=false){
                Text("Paper addition budget "+(preview?.budget?.let{money(it)}?:"—")+" · remaining shared cap "+(preview?.remainingPaperBudget?.let{money(it)}?:"—"))
                OutlinedTextField(value=step,onValueChange={step=it;saved=false},label={Text("Maximum per paper addition (₹)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
                Text("0.5% fee reserve. Shared research cap = 3 × step budget across current holdings. No available-cash verification or order authority.",style=MaterialTheme.typography.bodySmall)
                Button(onClick={scope.launch{saved=viewModel.savePortfolioStepBudget(amount?:0.0);preview=viewModel.portfolioShadowSnapshot()}},enabled=amount!=null){Text(if(saved)"Saved" else "Save budget")}
                OutlinedButton(onClick={scope.launch{inventoryBusy=true;try{inventoryMessage=viewModel.refreshPortfolioInventory();preview=viewModel.portfolioShadowSnapshot()}finally{inventoryBusy=false}}},enabled=!inventoryBusy){Text(if(inventoryBusy)"Refreshing…" else "Refresh Alpha holdings")}
                if(inventoryMessage.isNotBlank())Text(inventoryMessage)
                Text("Paper only: upward +5/10/15%, downward −10/20/30%, one observed addition per stage. Profit ladder uses paper average; protection starts at +20% of original reference, peak minus 5/8/10 reference points; final stage closes paper residual. Sampled evidence is not candle or broker fill evidence.",style=MaterialTheme.typography.bodySmall)
            }
        }
        if(positions.isNotEmpty())item{
            Text("Managed positions · broker protection",fontWeight=FontWeight.Bold)
            positions.forEach{position->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp)){PositionRow(position,research)}}}
        }
        if(rows.isEmpty())item{Text(if(preview?.inventoryAt==null)"Alpha inventory unavailable. Open budget & data to refresh." else if(allRows.isEmpty())"No cached holdings." else "No matches. Change filters.")}
        items(rows,key={it.holding.isin.ifBlank{it.holding.symbol}}){r->
            val h=r.holding;val state=r.state;val price=mark(r)
            val gross=com.multify.traderpro.engine.SectionDailyOutcomePolicy.move(h.average,price)
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(h.symbol,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                        Text(gross?.let{String.format(Locale.US,"%+.2f%%",it)}?:"—",fontWeight=FontWeight.Bold,color=if(gross!=null&&gross<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Column{Text("Avg",style=MaterialTheme.typography.labelSmall);Text(money(h.average),fontWeight=FontWeight.Bold)}
                        Column{Text("Marked price",style=MaterialTheme.typography.labelSmall);Text(price?.let{money(it)}?:"—",fontWeight=FontWeight.Bold)}
                        Column{Text("Shares",style=MaterialTheme.typography.labelSmall);Text(h.quantity.toString(),fontWeight=FontWeight.Bold)}
                    }
                    Text(if(r.mark!=null)r.markSource+(if(h.price!=null)" · "+stamp(h.priceAtMs) else "") else if(price!=null)"EOD "+research.latestDay else "Price unavailable",style=MaterialTheme.typography.labelSmall)
                    val action=when{
                        state?.changed==true->"RECONCILE RESEARCH"
                        state!=null&&state.paperRemaining==0->"PAPER CYCLE CLOSED"
                        state?.armed==true->"PROTECT PROFIT · PAPER"
                        r.candidate.kind=="UP_RESEARCH"->"UPWARD AVERAGING · PAPER"
                        r.candidate.kind=="DOWN_RESEARCH"->"DOWNWARD AVERAGING · PAPER"
                        else->r.candidate.kind
                    }
                    Text(action,fontWeight=FontWeight.Bold,color=if(state?.changed==true)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    if(state!=null&&!state.changed){
                        val profit=policy.nextProfit(state)
                        val protection=policy.nextProtection(state)
                        Text("Paper profit "+(profit?.let{money(it)}?:"—")+" · protection "+(protection?.let{money(it)}?:"not active"),style=MaterialTheme.typography.bodySmall)
                        if(!state.armed&&state.paperRemaining>0)Text("Next add: ↑ "+(policy.nextUp(state)?.let{money(it)}?:"complete")+" / ↓ "+(policy.nextDown(state)?.let{money(it)}?:"complete"),style=MaterialTheme.typography.bodySmall)
                    }
                    Text(r.candidate.reason,style=MaterialTheme.typography.labelSmall,maxLines=2)
                    DisclosureSection("details",initiallyExpanded=false){
                        Text("Actual free "+h.free+" · T1 "+h.t1)
                        SessionMoveLabel(research,h.symbol)
                        if(r.candidate.quantity>0)Text("Sampled setup estimate "+r.candidate.quantity+" shares · not a broker order")
                        r.trend?.let{Text("Daily bars "+it.count+" · EMA20 "+money(it.ema20)+" · EMA50 "+money(it.ema50)+" · ATR "+money(it.atr))}
                        if(state!=null){
                            Text("Paper shares "+state.paperRemaining+" · average "+money(state.paperAverage)+" · peak "+money(state.peak))
                            Text("Paper stages ↑ "+state.upStage+"/3 · ↓ "+state.downStage+"/3 · additions "+money(state.addedCost))
                            policy.levels(state).forEachIndexed{i,v->Text("Paper protection "+(i+1)+" · "+money(v)+if(i<state.stages)" · sampled touch" else " · waiting")}
                            state.events.takeLast(5).reversed().forEach{ev->Text(ev.kind.removePrefix("PAPER_").replace('_',' ')+" · "+ev.paperQuantity+" paper shares · "+money(ev.observed)+" · "+stamp(ev.at),style=MaterialTheme.typography.labelSmall)}
                            if(state.changed)OutlinedButton(onClick={reconcileSymbol=h.symbol}){Text("Start new research cycle")}
                        }
                    }
                }
            }
        }
    }
    reconcileSymbol?.let{symbol->
        AlertDialog(onDismissRequest={reconcileSymbol=null},title={Text("Reconcile "+symbol+" research?")},text={Text("Archive the previous paper cycle and adopt the fresh observed holding. No broker order or protection change.")},
            confirmButton={TextButton(onClick={reconcileSymbol=null;scope.launch{inventoryMessage=if(viewModel.reconcilePortfolioResearch(symbol))"Research cycle reconciled" else "Fresh inventory and market sample required";preview=viewModel.portfolioShadowSnapshot()}}){Text("Reconcile research")}},
            dismissButton={TextButton(onClick={reconcileSymbol=null}){Text("Cancel")}})
    }
}
