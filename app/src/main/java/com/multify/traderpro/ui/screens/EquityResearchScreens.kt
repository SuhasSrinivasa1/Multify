@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.multify.traderpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multify.traderpro.data.repository.EquityResearchSnapshot
import com.multify.traderpro.data.repository.LargeWatchEvidence
import com.multify.traderpro.engine.LargeCapEquityObservation
import com.multify.traderpro.engine.SwingPullbackResearchPolicy
import com.multify.traderpro.engine.SwingMarketContextPolicy
import com.multify.traderpro.engine.NseEquitySessionCalendar
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun pc(v: Double?): String = v?.takeIf { it.isFinite() }
    ?.let { String.format(Locale.US,"%+.2f%%",it) } ?: "—"
private fun price(v: Double): String = String.format(Locale.US,"₹%,.2f",v)
private fun lowDistanceLabel(distancePct: Double, months: Int): String = when {
    distancePct < -0.000001 -> String.format(Locale.US,"%.2f%% BELOW previous %dM low",kotlin.math.abs(distancePct),months)
    distancePct > 0.000001 -> String.format(Locale.US,"%.2f%% ABOVE previous %dM low",distancePct,months)
    else -> "AT previous ${months}M low"
}
private fun oneMonthDistanceLabel(distancePct: Double): String = when {
    distancePct < -0.000001 -> String.format(Locale.US,"%.2f%% below previous 1M low",kotlin.math.abs(distancePct))
    distancePct > 0.000001 -> String.format(Locale.US,"%.2f%% above previous 1M low",distancePct)
    else -> "at previous 1M low"
}
private val india=ZoneId.of("Asia/Kolkata")
private fun atIst(ms: Long): String =
    if(ms<=0L) "Not yet fetched" else Instant.ofEpochMilli(ms).atZone(india)
        .format(DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm 'IST'"))

@Composable
internal fun LargeCapResearchScreen(state: TraderUiState, onRefresh: () -> Unit) {
    val r=state.equityResearch
    var capFilter by rememberSaveable { mutableStateOf("LARGE_CAP") }
    val selected=r.largeCaps.filter{capFilter=="ALL" || (r.researchMarketCaps[it.symbol]?:"UNCLASSIFIED")==capFilter}
    val intraday=selected.filter { it.intradayResearch }
    val swing=selected.filter { it.swingResearch }
    LazyColumn(
        modifier=Modifier.fillMaxSize(),
        contentPadding=PaddingValues(14.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)
    ) {
        item {
            ResearchNotice("LARGE · ALL MARKET-CAP RESEARCH", "Research only · cash shares · Fixed is unchanged")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=capFilter=="ALL",onClick={capFilter="ALL"},label={Text("All")})
                FilterChip(selected=capFilter=="LARGE_CAP",onClick={capFilter="LARGE_CAP"},label={Text("Large")})
                FilterChip(selected=capFilter=="MID_CAP",onClick={capFilter="MID_CAP"},label={Text("Mid")})
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(selected=capFilter=="SMALL_CAP",onClick={capFilter="SMALL_CAP"},label={Text("Small")})
                FilterChip(selected=capFilter=="UNCLASSIFIED",onClick={capFilter="UNCLASSIFIED"},label={Text("Unclassified")})
            }
            Text("AMFI ${r.marketCapClassificationPeriod.ifBlank{"unavailable"}} · ${selected.size} usable histories in selected cohort · last local calculation ${atIst(r.researchSnapshotAtMs)}",style=MaterialTheme.typography.labelSmall)
            Text("Mid/small cap results are an unvalidated extension of the existing research rule, not live orders.",style=MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            Text("Intraday momentum + multi-day swing opportunities",style=MaterialTheme.typography.titleMedium)
            Text("Swing: EOD trend watch for the next session. Intraday: fresh Fixed-sweep strength during the session. Nonqualifying stocks are monitored internally but hidden.",style=MaterialTheme.typography.bodySmall)
            Text("EOD ${r.latestDay.ifBlank{"not loaded"}} · ${r.completedDays} sessions",style=MaterialTheme.typography.bodySmall)
            if(r.lastError.isNotBlank())Text("Archive: "+r.lastError,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
            DisclosureSection("market context and archive details",initiallyExpanded=false) {
            Text("Universe: ${r.memberSource} · ${r.largeCaps.size} stocks with usable EOD history",
                style=MaterialTheme.typography.bodySmall)
            Text("Daily prices: ${r.latestDay.ifBlank { "not loaded" }} · ${r.completedDays} available sessions",
                style=MaterialTheme.typography.bodySmall)
            val archiveStatus = r.lastError.ifBlank {
                if (r.lastSuccessfulImportAtMs > 0L) "last import succeeded" else "no successful NSE archive import recorded"
            }
            Text("NSE archive status: $archiveStatus · last attempt ${atIst(r.refreshAtMs)} · last successful import ${atIst(r.lastSuccessfulImportAtMs)}",
                style=MaterialTheme.typography.labelSmall)
            Text("Intraday pulse: ${if(r.currentPulseAtMs>0)atIst(r.currentPulseAtMs) else "No fresh, complete Fixed sweep"}",
                style=MaterialTheme.typography.bodySmall)
            Text("Nifty 50 official EOD (${r.niftyContextDay.ifBlank { "unavailable" }}): ${r.niftyEodRegime} · day ${pc(r.niftyEodMovePct)} · previous ${pc(r.niftyPreviousEodMovePct)} · 5 sessions ${pc(r.niftyFiveDayMovePct)}",
                style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
            Text("Nifty index P/E ${r.niftyIndexPe?.let { String.format(Locale.US,"%.2fx",it) } ?: "missing"} · index P/B ${r.niftyIndexPb?.let { String.format(Locale.US,"%.2fx",it) } ?: "missing"} · sourced NSE index CSV, never stock P/B",
                style=MaterialTheme.typography.labelSmall)
            Text("Live large-cap breadth PROXY ${r.liveLargeCapBreadthProxyPct?.let { String.format(Locale.US,"%.1f%% positive",it) } ?: "unavailable"}; not the live Nifty index. Live Nifty regime is not claimed without a verified index quote.",
                style=MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(5.dp))

            }
            OutlinedButton(onClick=onRefresh) { Text("Refresh local research view") }
            Text("No extra Groww requests. Intraday observations reuse Fixed's existing NSE-wide LTP sweep; the EOD history updates after-hours.",
                style=MaterialTheme.typography.labelSmall)
        }
        item {
            Text("Intraday watch · ${intraday.size}",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            if(intraday.isEmpty()) Text(
                if(r.currentPulseAtMs==0L) "No fresh intraday sweep. Watching begins after valid Fixed market snapshots during NSE hours."
                else "No candidates currently satisfy the experimental relative-strength conditions.",
                style=MaterialTheme.typography.bodySmall
            )
        }
        items(intraday, key={ "intraday_${it.symbol}" }) { row ->
            LargeCapRow(row,"INTRADAY SHADOW",r.latestDay,r.largeWatchEvidence[row.symbol],r.researchMarketCaps[row.symbol]?:"UNCLASSIFIED",r)
        }
        item {
            Text("Swing watch · ${swing.size}",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            if(swing.isEmpty()) Text(
                if(r.completedDays<60) "Awaiting daily NSE archive backfill; swing evidence is incomplete."
                else "No confirmed research-only trend candidates from available EOD history.",
                style=MaterialTheme.typography.bodySmall
            )
        }
        items(swing,key={"swing_${it.symbol}"}) { row ->
            LargeCapRow(row,"SWING SHADOW",r.latestDay,r.largeWatchEvidence[row.symbol],r.researchMarketCaps[row.symbol]?:"UNCLASSIFIED",r)
        }
        item {
            Text("Daily shadow-learning ledger",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            DisclosureSection("learning methodology and outcomes",initiallyExpanded=false) {
            Text("Existing SWING/INTRADAY candidates are captured once per symbol/day with ${r.largeWatchEvidence.values.firstOrNull()?.features?.size ?: 0} evidence fields; missing P/B or Nifty data stays missing. Outcome: 3rd future EOD close for Swing, same-day EOD close for Intraday; +0.50% is a research label, NOT a fill/target-before-stop claim.",
                style=MaterialTheme.typography.bodySmall)
            Text("Variants evolve by observed performance, not by changing Fixed. Shadow freeze eligibility requires ≥100 matured calls, ≥20 independent days, ≥90% observed success, ≥85% Wilson lower bound and separate chronological holdout evidence. Never automatically promote into trading.",
                style=MaterialTheme.typography.labelSmall)
            r.largeWatchLearning.take(10).forEach { m ->
                Text("${m.type} / ${m.variant}: ${m.hits}/${m.matured} · ${String.format(Locale.US,"%.1f%%",m.hitRatePct)} observed · conservative ${String.format(Locale.US,"%.1f%%",m.wilsonLowerPct)} · ${m.independentDays} days · ${if(m.researchFreezeEligible)"RESEARCH FREEZE ELIGIBLE" else "LEARNING"}",
                    style=MaterialTheme.typography.bodySmall)
            }
            if(r.largeWatchLearning.isEmpty()) Text("No matured forward-outcome observations yet; data collection starts as each next EOD becomes available.",
                style=MaterialTheme.typography.bodySmall)
            }

        }
        item {
            Text("These are research hypotheses, not broker instructions or verified profitable trading rules. No independent BUY, SELL, short or overnight-exit automation is enabled.",
                style=MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun LargeCapRow(r: LargeCapEquityObservation, label: String, eodDate: String = "", evidence: LargeWatchEvidence? = null, cap: String = "UNCLASSIFIED", snapshot: EquityResearchSnapshot = EquityResearchSnapshot()) {
    var evidenceExpanded by rememberSaveable(r.symbol,label) { mutableStateOf(false) }
    Card(shape=MaterialTheme.shapes.large,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(r.symbol,fontWeight=FontWeight.Bold)
                Text(label,style=MaterialTheme.typography.labelSmall,
                    color=MaterialTheme.colorScheme.primary)
            }
            val reference = researchEntryReference(snapshot,r.symbol,preferPullback=label=="SWING SHADOW",preferEodPullback=label=="SWING SHADOW")
            CompactTradePrices(reference.price, null, null, entryLabel = if(label=="SWING SHADOW") "Pullback reference" else "Entry reference")
            Text(reference.source+" · research only", style = MaterialTheme.typography.labelSmall)
             val watchKind=if(label=="SWING SHADOW")"SWING" else "INTRADAY"
             val maturedWatch=snapshot.largeWatchOutcomes[watchKind+"|"+r.symbol]
             val pulse=snapshot.entryPulsePrices[r.symbol]
             val pulseFresh=pulse!=null && snapshot.currentPulseAtMs>0L && System.currentTimeMillis()-snapshot.currentPulseAtMs in 0L..180_000L
             val swingZone=if(watchKind=="SWING")com.multify.traderpro.engine.SwingPullbackResearchPolicy.evaluate(r.close,r.ema20,r.ema50) else null
             if(watchKind=="SWING") {
                 val swingStatus=when {
                     maturedWatch!=null -> "RESEARCH COMPLETE · 3-session benchmark "+String.format(Locale.US,"%+.2f%%",maturedWatch.returnPct)
                     swingZone!=null && pulseFresh && pulse!! in swingZone.lower..swingZone.upper -> "ENTRY ZONE REACHED · WAIT FOR INDEPENDENT CONFIRMATION"
                     swingZone!=null && pulseFresh && pulse!!<swingZone.lower -> "BELOW SUPPORT · WAIT FOR A NEW VALID SETUP"
                     else -> "WAITING FOR PULLBACK"
                 }
                 Text("SWING STATUS · "+swingStatus,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodySmall,
                     color=if(swingStatus.startsWith("RESEARCH COMPLETE"))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
              } else {
                  Text(if(maturedWatch!=null) "INTRADAY EOD COMPLETE · "+String.format(Locale.US,"%+.2f%%",maturedWatch.returnPct)
                      else "INTRADAY EOD RESULT · WAITING FOR VALIDATED CLOSE",style=MaterialTheme.typography.labelSmall)
              }
              val dailyMove=snapshot.eodDailyMovePct[r.symbol]
              Text("DAILY EOD MOVE · "+(dailyMove?.let{String.format(Locale.US,"%+.2f%%",it)}?:"unavailable")+" · "+eodDate,
                  style=MaterialTheme.typography.labelSmall,
                  color=when{dailyMove==null->MaterialTheme.colorScheme.onSurfaceVariant;dailyMove>0.05->MaterialTheme.colorScheme.primary;dailyMove< -0.05->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant})
            DisclosureSection("details", initiallyExpanded = false) {
            Text("${cap.replace('_',' ')} · ${r.sector.ifBlank{"sector unknown"}} · EOD ${price(r.close)}",style=MaterialTheme.typography.bodySmall)
            if(maturedWatch!=null) {
                val result=when{maturedWatch.returnPct>=0.50->"POSITIVE";maturedWatch.returnPct< -0.05->"NEGATIVE";else->"FLAT / BELOW +0.50%"}
                Text((if(watchKind=="SWING")"3-SESSION RESEARCH COMPLETE" else "INTRADAY EOD COMPLETE")+" · "+result+" · "+
                    String.format(Locale.US,"%+.2f%%",maturedWatch.returnPct)+" · "+maturedWatch.outcomeDay,
                    fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodySmall,
                    color=if(maturedWatch.returnPct>0.05)MaterialTheme.colorScheme.primary else if(maturedWatch.returnPct< -0.05)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if(watchKind=="SWING")Text("Benchmark is measured from the original EOD watch close, not from an executed pullback entry or actual trade P&L.",style=MaterialTheme.typography.labelSmall)
            } else Text(if(watchKind=="SWING")"3-session research result · WAITING FOR MATURITY" else "Intraday EOD result · WAITING FOR VALIDATED CLOSE",
                style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("5-day ${pc(r.fiveDayPct)} · 20-day ${pc(r.twentyDayPct)} · ${if(r.comparisonBasis=="SECTOR_PEERS")"sector peers" else "broad peers"} ${pc(r.sectorFiveDayPct)}",
                style=MaterialTheme.typography.bodySmall)
            DisclosureSection("technical indicators",initiallyExpanded=false) {
            Text("5-day relative strength ${pc(r.relativeFiveDayPct)} · ${if(r.comparisonBasis=="SECTOR_PEERS")"sector" else "broad peer"} breadth ${pc(r.sectorBreadthPct)}",
                style=MaterialTheme.typography.bodySmall)
            Text("EMA20 ${price(r.ema20)} · EMA50 ${price(r.ema50)} · volume acceleration ${r.volumeAcceleration?.let { String.format(Locale.US,"%.2fx",it) } ?: "unknown"}",
                style=MaterialTheme.typography.labelSmall)

            }
            if(r.intradayPct!=null) Text("Intraday pulse ${pc(r.intradayPct)} · vs ${if(r.comparisonBasis=="SECTOR_PEERS")"sector" else "broad"} peers ${pc(r.intradayRelativePct)}",
                style=MaterialTheme.typography.bodySmall)
            if(evidence!=null) {
                val sectorDaily=evidence.features["sector_eod_move_pct"]
                val niftyDaily=evidence.features["nifty_eod_move_pct"]
                val ratio=evidence.features["stock_pe"]
                Text("NIFTY EOD ${evidence.niftyRegime} ${pc(niftyDaily)} · NSE sector ${evidence.sectorIndex ?: "not mapped"}: ${evidence.sectorRegime} ${pc(sectorDaily)}",
                    style=MaterialTheme.typography.bodySmall)
                if(label=="SWING SHADOW") {
                    val context=SwingMarketContextPolicy.classify(evidence.features)
                    val niftyFive=evidence.features["nifty_5d_move_pct"]
                    val sectorFive=evidence.features["sector_5d_move_pct"]
                    val breadth=evidence.features["sector_peer_breadth_pct"]
                    Text("Market alignment: ${context.label} · Nifty 5D ${pc(niftyFive)} · sector 5D ${pc(sectorFive)} · sector breadth ${pc(breadth)}",
                        fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodySmall,
                        color=when(context.code) {
                            "SUPPORTIVE" -> MaterialTheme.colorScheme.primary
                            "HEADWIND" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        })
                    Text("Market context is measured alongside stock strength; it is a research filter, not an automatic trade veto.",
                        style=MaterialTheme.typography.labelSmall)
                }
                Text("Stock P/E ${ratio?.let{String.format(Locale.US,"%.2fx",it)} ?: "unavailable"} · Stock P/B unverified · ${evidence.features.size} tracked daily measures",
                    style=MaterialTheme.typography.bodySmall)
                Text("Sector index data: ${evidence.marketDate.ifBlank{"not yet imported"}} · no inferred live Nifty quote",
                    style=MaterialTheme.typography.labelSmall)
                OutlinedButton(onClick={ evidenceExpanded=!evidenceExpanded },modifier=Modifier.fillMaxWidth()) {
                    Text(if(evidenceExpanded)"Hide daily evidence" else "Show all ${evidence.features.size} daily measures")
                }
                if(evidenceExpanded){
                    evidence.features.forEach { (metric,value) ->
                        Text("${metric.replace('_',' ')}: ${value?.takeIf{it.isFinite()}?.let { String.format(Locale.US,"%.3f",it) } ?: "MISSING"}",
                            style=MaterialTheme.typography.labelSmall)
                    }
                    Text("Feature EOD: ${evidence.eodDate}; market index EOD: ${evidence.marketDate.ifBlank{"unavailable"}}. Stock P/B is missing until a sourced fundamentals feed exists. Snapshot only; no live execution authority.",
                        style=MaterialTheme.typography.labelSmall)
                }
            }
            if(r.swingResearch && label == "SWING SHADOW") {
                val zone = SwingPullbackResearchPolicy.evaluate(r.close,r.ema20,r.ema50)
                if(zone != null) {
                    Text("Pullback reference ${price(zone.preferred)} · watch zone ${price(zone.lower)}–${price(zone.upper)}",
                        fontWeight=FontWeight.Bold,style=MaterialTheme.typography.bodyMedium)
                    val decline=(1.0-zone.preferred/r.close)*100.0
                    Text("Based on ${eodDate.ifBlank { "latest saved EOD" }} close; requires a ${String.format(Locale.US,"%.2f%%",decline)} decline to the reference. ${if(zone.distantPullback)"EXTENDED — do not chase." else "Watch for a pullback."} A decline is not predicted; no buy until independently confirmed. A break below support may invalidate the setup.",
                        style=MaterialTheme.typography.labelSmall)
                    val now=System.currentTimeMillis()
                    val pulseAt=snapshot.currentPulseAtMs
                    val pulse=snapshot.entryPulsePrices[r.symbol]
                    val today=Instant.ofEpochMilli(now).atZone(india).toLocalDate()
                    val pulseFresh=pulseAt>0L && now-pulseAt in 0L..180_000L &&
                        Instant.ofEpochMilli(pulseAt).atZone(india).toLocalDate()==today &&
                        NseEquitySessionCalendar.isOpen(Instant.ofEpochMilli(now).atZone(india)) &&
                        pulse!=null && pulse.isFinite() && pulse>0.0
                    val livePulse=if(pulseFresh) pulse else null
                    val status=when {
                        livePulse==null -> "AWAITING FRESH LIVE PRICE · EOD reference only"
                        livePulse in zone.lower..zone.upper -> "PULLBACK ZONE REACHED · CONFIRMATION PENDING"
                        livePulse < zone.lower -> "BELOW EMA20 WATCH ZONE · REASSESS; NOT A BUY"
                        else -> "WAITING FOR PULLBACK · latest sweep ${price(livePulse)}"
                    }
                    Text(status,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelMedium)
                    Text("A zone touch does not trigger a BUY. Wait for separately validated stabilization and recovery evidence. No swing target, stop or order is defined here.",
                        style=MaterialTheme.typography.labelSmall)
                }
            }
            }
        }
    }
}

@Composable
internal fun SixMonthLowResearchScreen(state: TraderUiState, onScan: (Int) -> Unit, onImport: () -> Unit) {
    val research=state.equityResearch
    var selectedMonths by rememberSaveable { mutableStateOf(3) }
    var lowMode by rememberSaveable { mutableStateOf("NEAR") }
    var search by rememberSaveable { mutableStateOf("") }
    var capFilter by rememberSaveable { mutableStateOf("ALL") }
    val isThree=selectedMonths==3
    val historyReady=if(isThree)research.threeMonthHistoryComplete else research.sixMonthHistoryComplete
    val strictRows=if(isThree)research.adaptiveLowThreeRows else research.adaptiveLowSixRows
    val singleRows=if(isThree)research.singleRebound3 else research.singleRebound6
    val discoveryRows=if(isThree)research.historicalLow3 else research.historicalLow6
    val result=if(lowMode=="SINGLE")singleRows else strictRows
    val discoveryMode=lowMode=="NEAR" || lowMode=="BREAKDOWN"
    val discovery=discoveryRows.filter{if(lowMode=="BREAKDOWN")it.distancePct<0 else it.distancePct>=0}
    val scan=if(isThree)research.adaptiveLowThreeRun else research.adaptiveLowSixRun
    val learning=if(lowMode=="SINGLE") {
        if(isThree)research.singleReboundLearning3 else research.singleReboundLearning6
    } else if(isThree)research.adaptiveLowThreeLearning else research.adaptiveLowSixLearning
    val discoveryReady=if(isThree)research.lowDiscoveryReady3 else research.lowDiscoveryReady6
    val strictFresh=historyReady && scan!=null && scan.day==research.latestDay
    val scanFresh=strictFresh && (lowMode=="STRICT" || discoveryReady)
    val categoryRows=if(discoveryMode)discovery.map{it.marketCapCategory} else result.map{it.marketCapCategory}
    val discoveryVisible=if(scanFresh && discoveryMode)discovery.filter{
        (capFilter=="ALL" || it.marketCapCategory==capFilter) &&
        (search.isBlank() || it.symbol.contains(search.trim(),true) || it.companyName.contains(search.trim(),true) || it.sector.contains(search.trim(),true))
    }.sortedBy{kotlin.math.abs(it.distancePct)} else emptyList()
    // Closest confirmed approaches first. No "hot" API request or dynamic
    // eligibility change occurs on this UI thread.
    fun countLabel(category:String):String = if(!scanFresh) "—" else categoryRows.count{it==category}.toString()
    val counts=if(scanFresh)categoryRows.groupingBy{it}.eachCount() else emptyMap()
    val visible=remember(result,scanFresh,search,capFilter,discoveryMode) {
        if(!scanFresh || discoveryMode) emptyList() else result.filter {
            (capFilter=="ALL" || it.marketCapCategory==capFilter) &&
                (search.isBlank() || it.symbol.contains(search.trim(),true) ||
                it.companyName.contains(search.trim(),true) ||
                (it.sector?.contains(search.trim(),true)==true))
        }.sortedWith(
            compareBy<com.multify.traderpro.engine.AdaptiveLowCandidate> {
                if(it.phase=="IN_ENTRY_ZONE")0 else 1
            }.thenBy{it.distanceAboveSupportPct}
                .thenByDescending{it.reactions.size}
                .thenByDescending{it.patternScore}.thenBy{it.symbol}
        )
    }
    LazyColumn(
        modifier=Modifier.fillMaxSize().testTag("six-month-low-screen"),
        contentPadding=PaddingValues(14.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)
    ) {
        item {
            ResearchNotice(
                "NSE HISTORICAL LOWS",
                "Four separate research views · no automatic BUY"
            )
            Text(
                "Near historical lows is broad discovery; single rebound is a shadow challenger; repeated rebound is the unchanged original rule. Breakdown means the close is below the previous period low.",
                style=MaterialTheme.typography.bodyMedium
            )
            Text(
                "All views use the same validated NSE EOD archive. Prior-period lows exclude the latest session; no additional Groww requests.",
                style=MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(selected=isThree,onClick={selectedMonths=3},
                    label={Text("3M")},modifier=Modifier.testTag("low-range-3m"))
                FilterChip(selected=!isThree,onClick={selectedMonths=6},
                    label={Text("6M")},modifier=Modifier.testTag("low-range-6m"))
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=lowMode=="NEAR",onClick={lowMode="NEAR"},label={Text("Near lows")})
                FilterChip(selected=lowMode=="BREAKDOWN",onClick={lowMode="BREAKDOWN"},label={Text("Breakdown")})
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=lowMode=="SINGLE",onClick={lowMode="SINGLE"},label={Text("1 rebound · shadow")})
                FilterChip(selected=lowMode=="STRICT",onClick={lowMode="STRICT"},label={Text("2+ rebounds")})
            }
            Text(when(lowMode){
                "NEAR"->"Close at or up to 5% above the prior low. Not a reversal signal."
                "BREAKDOWN"->"Close below the prior low. Support may have failed; not a buy list."
                "SINGLE"->"At least one qualifying historical rebound; only minimum reaction count differs from the strict rule."
                else->"Original repeated support retest: at least two prior +5% rebounds."
            },style=MaterialTheme.typography.bodySmall)
            Text(
                "Latest validated exchange EOD: ${research.latestDay.ifBlank{"not imported"}} · ${if(isThree)research.threeMonthCompletedDays else research.completedDays} archive sessions",
                style=MaterialTheme.typography.bodySmall
            )
            DisclosureSection("archive provenance",initiallyExpanded=false) {
            val archiveStatus = research.lastError.ifBlank {
                if (research.lastSuccessfulImportAtMs > 0L) "last import succeeded" else "no successful NSE archive import recorded"
            }
            Text("NSE archive status: $archiveStatus · last attempt ${atIst(research.refreshAtMs)} · last successful import ${atIst(research.lastSuccessfulImportAtMs)}",
                style=MaterialTheme.typography.labelSmall)
            if(research.lastSource.isNotBlank()) {
                val sourceLabel=if(research.lastSource=="USER_SELECTED_NSE_REPORT")
                    "user-selected NSE report (local validation)" else "NSE archive HTTP"
                Text("Last successful import source: $sourceLabel",style=MaterialTheme.typography.labelSmall)
            }

            }
            if(scanFresh) {
                Text(
                    "Completed full-NSE EOD scan: ${scan!!.allNseEquitySymbols} EQ symbols · ${scan.historicallyCompleteSymbols} symbols with adequate ${selectedMonths}M history · ${categoryRows.size} matches in selected view",
                    style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold
                )
                Text("Cached analysis completed ${atIst(scan.completedAtMs)}; no Groww market-data use.",
                    style=MaterialTheme.typography.labelSmall)
            } else {
                Text(
                    if(!historyReady && research.latestDay.isBlank() && research.lastError.isNotBlank())
                        "SOURCE UNAVAILABLE — no validated EOD session is stored. Import official NSE reports or wait for archive recovery; no support-pattern claim will be made."
                    else if(!historyReady && research.latestDay.isBlank())
                        "NO VALIDATED EOD DATA IMPORTED — historical coverage is empty; no support-pattern claim will be made."
                    else if(!historyReady)
                        "HISTORY BUILDING — validated EOD data exists but full ${selectedMonths}M coverage is not yet ready; no support-pattern claim will be made."
                    else "PENDING AFTER-HOURS FULL-NSE PATTERN SCAN — no current-day precomputed local watchlist yet.",
                    color=MaterialTheme.colorScheme.error,
                    style=MaterialTheme.typography.bodySmall
                )
            }
            DisclosureSection("market context and import schedule",initiallyExpanded=false) {
            Text(
                "Last sourced Nifty EOD: ${research.niftyContextDay.ifBlank{"unknown"}} · ${research.niftyEodRegime} ${pc(research.niftyEodMovePct)}. Sector readings are attached only when an actual matching NSE index is available.",
                style=MaterialTheme.typography.bodySmall
            )
            Text(
                "NSE archives and optional legacy OHLC backfill run only during 18:30–08:00 IST. During market hours, Scan Now reads LOCAL results; Fixed and Working Range keep their Groww API bandwidth.",
                style=MaterialTheme.typography.labelSmall
            )

            }
            Button(onClick={onScan(selectedMonths)},enabled=!state.researchScanning,
                modifier=Modifier.fillMaxWidth().testTag("six-month-low-scan-now")) {
                if(state.researchScanning) {
                    CircularProgressIndicator(Modifier.size(18.dp),
                        strokeWidth=2.dp,color=MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Recalculating…")
                } else Text("Refresh research / Scan Now")
            }
            OutlinedButton(onClick=onImport,enabled=!state.researchScanning,
                modifier=Modifier.fillMaxWidth().testTag("import-official-nse-eod")) {
                Text("Import official NSE EOD files")
            }
            DisclosureSection("file import instructions",initiallyExpanded=false) {
            Text(
                "Fallback when NSE archive access is blocked: download UDiFF ZIP or Full Bhavcopy CSV files from the official NSE All Reports page, then select multiple files here. Date, OHLC, duplicate-symbol and minimum 1,500 EQ-row checks are applied. File origin is not cryptographically verified. Import is paused during market hours and 08:30-09:15 pre-open warmup; zero Groww/network calls.",
                style=MaterialTheme.typography.labelSmall
            )

            }
            val storedSessions=if(isThree)research.threeMonthCompletedDays else research.completedDays
            val requiredSessions=if(isThree)55 else 105
            Text("Validated sessions: $storedSessions / $requiredSessions minimum · date span also required",style=MaterialTheme.typography.labelSmall)
            LinearProgressIndicator(progress={ (storedSessions.toFloat()/requiredSessions).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
            if(research.archiveProgress.isNotBlank())Text(research.archiveProgress,style=MaterialTheme.typography.labelSmall)
            if(research.lastError.isNotBlank())
                Text("Exchange archive status: ${research.lastError}",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
            Text(
                "CAUTION: Prices are corporate-action UNADJUSTED unless verified. Review splits, dividends, actual liquidity, earnings and live price before placing any MANUAL staged entry. Do not automatically average down through invalidated support.",
                style=MaterialTheme.typography.labelSmall
            )
        }
        item {
            Text("Market cap · AMFI ${research.marketCapClassificationPeriod.ifBlank{"dataset unavailable"}} · ${research.marketCapClassificationCount} NSE symbols in asset",
                style=MaterialTheme.typography.bodySmall)
            if(research.marketCapClassificationCount==0)
                Text("Classification asset unavailable — no size is guessed.",color=MaterialTheme.colorScheme.error)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=capFilter=="ALL",onClick={capFilter="ALL"},label={Text("All ${if(scanFresh)categoryRows.size.toString() else "—"}")},modifier=Modifier.testTag("low-cap-all"))
                FilterChip(selected=capFilter=="LARGE_CAP",onClick={capFilter="LARGE_CAP"},label={Text("Large ${countLabel("LARGE_CAP")}")},modifier=Modifier.testTag("low-cap-large"))
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=capFilter=="MID_CAP",onClick={capFilter="MID_CAP"},label={Text("Mid ${countLabel("MID_CAP")}")},modifier=Modifier.testTag("low-cap-mid"))
                FilterChip(selected=capFilter=="SMALL_CAP",onClick={capFilter="SMALL_CAP"},label={Text("Small ${countLabel("SMALL_CAP")}")},modifier=Modifier.testTag("low-cap-small"))
            }
            FilterChip(selected=capFilter=="UNCLASSIFIED",onClick={capFilter="UNCLASSIFIED"},label={Text("Unclassified ${countLabel("UNCLASSIFIED")}")},modifier=Modifier.testTag("low-cap-unclassified"))
            val capAudit=if(isThree)research.lowCapAudit3 else research.lowCapAudit6
            var expandedAudit by rememberSaveable { mutableStateOf(false) }
            if(scanFresh && lowMode=="STRICT" && capFilter=="LARGE_CAP" && counts["LARGE_CAP"]==null) {
                Text("Large Cap: zero confirmed support-retest matches, not zero large-cap stocks.",fontWeight=FontWeight.SemiBold)
                Text("Requires two prior 5% rebounds within 10 sessions, rapid 2% rebounds, a repeated support cluster and a fresh decline to within 5% above support.",style=MaterialTheme.typography.bodySmall)
            }
            if(scanFresh && capAudit.isNotBlank()) {
                Text("Original strict strategy audit: "+capAudit.substringBefore("\nFirst rejection:"),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={expandedAudit=!expandedAudit}){Text(if(expandedAudit)"Hide rejection details" else "Why stocks failed · view rejection details")}
                if(expandedAudit)Text(capAudit.substringAfter("\nFirst rejection:",capAudit),style=MaterialTheme.typography.bodySmall)
            } else Text("Market-cap rejection audit pending after-hours scan. Missing data is not zero matches.",style=MaterialTheme.typography.bodySmall)
            Text("Price evidence date: ${research.latestDay.ifBlank{"unknown"}} · calculation time is not a newer market close.",style=MaterialTheme.typography.labelSmall)
            Text(when(lowMode) {
                "NEAR"->"Near previous historical lows"
                "BREAKDOWN"->"Below previous historical lows"
                "SINGLE"->"Single-rebound challenger"
                else->"Approaching repeated rebound zones"
            }+" · "+(if(discoveryMode)discoveryVisible.size else visible.size),
                style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            OutlinedTextField(value=search,onValueChange={search=it},singleLine=true,
                label={Text("Filter ticker, company or mapped sector")},
                modifier=Modifier.fillMaxWidth())
            if((if(discoveryMode)discoveryVisible.isEmpty() else visible.isEmpty())) Text(
                if(scanFresh && lowMode=="STRICT" && capFilter=="LARGE_CAP" && counts["LARGE_CAP"]==null)
                    "No qualifying large-cap support retests. See the rejection audit above."
                else if(scanFresh && (capFilter!="ALL" || search.isNotBlank()))
                    "No candidates match the selected filters. Choose All or clear the search."
                else if(scanFresh)
                    "No NSE EQ shares meet the selected research criteria today. An empty list is a valid outcome."
                else "No eligible list until the local after-hours scan completes.",
                style=MaterialTheme.typography.bodySmall
            )
        }
        items(discoveryVisible,key={"discovery_${selectedMonths}_${it.symbol}"}) { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(c.symbol,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    val reference=researchEntryReference(research,c.symbol)
                    CompactTradePrices(reference.price, null, null)
                    Text((if(c.distancePct<0)"Support breakdown · not a BUY" else "Watchlist only · no confirmed entry")+" · "+reference.source, style=MaterialTheme.typography.labelSmall)
                    DisclosureSection("details",initiallyExpanded=false) {
                    if(c.companyName.isNotBlank())Text(c.companyName,style=MaterialTheme.typography.bodySmall)
                    MarketCapBadge(c.marketCapCategory,null)
                    Text("EOD ${price(c.close)} · ${c.day}",style=MaterialTheme.typography.bodyMedium)
                    Text("Daily EOD move · "+(research.eodDailyMovePct[c.symbol]?.let{String.format(Locale.US,"%+.2f%%",it)}?:"unavailable"),
                        style=MaterialTheme.typography.labelSmall)
                    Text("Prior ${c.months}M low ${price(c.priorLow)} · ${c.priorLowDay}",style=MaterialTheme.typography.bodyMedium)
                    Text(lowDistanceLabel(c.distancePct,c.months),fontWeight=FontWeight.Bold,
                        color=if(c.distancePct<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text(if(c.distancePct<0)"SUPPORT BREAKDOWN — wait for fresh recovery evidence; not a BUY."
                        else "Watchlist only — wait for fresh price, volume and reversal evidence; no confirmed entry.",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        items(visible,key={"${lowMode}_${selectedMonths}M_${it.symbol}"}) { c ->
            AdaptiveLowOpportunityRow(c,lowMode=="SINGLE",research.eodDailyMovePct[c.symbol])
        }
        item {
            Text(if(discoveryMode)"Original rebound research audit (not discovery outcomes)" else "Adaptive research audit · ${selectedMonths}M",
                style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            Text(
                "Each independent observation is followed for ten FULL future EOD sessions. A +5% later EOD close is only a research rebound, not a fill or executable P&L. Unmatured observations remain unresolved.",
                style=MaterialTheme.typography.bodySmall
            )
            if(learning.isEmpty()) Text("No matured prospective rebound observations yet.",
                style=MaterialTheme.typography.bodySmall)
            learning.take(8).forEach{m->
                Text(
                    "${m.variant.replace('_',' ')} · ${m.successes}/${m.matured} observed (${String.format(Locale.US,"%.1f%%",m.observedPct)}) · ${m.independentDays} independent dates · lower bound ${String.format(Locale.US,"%.1f%%",m.wilsonLowerPct)} · ${if(m.researchFreezeEligible)"SHADOW FREEZE REVIEW" else "LEARNING"}",
                    style=MaterialTheme.typography.labelSmall
                )
            }
            Text(
                "Research freeze review requires 100+ matured calls, 20+ independent days, >=90% observed outcomes, >=85% conservative confidence and a valid chronological holdout. Nothing here changes Fixed, Working Range, Alpha, Beta or broker orders.",
                style=MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun AdaptiveLowOpportunityRow(c: com.multify.traderpro.engine.AdaptiveLowCandidate, singleShadow:Boolean=false, dailyMovePct:Double?=null) {
    var expanded by rememberSaveable(c.symbol,c.months,c.asOfDay) { mutableStateOf(false) }
    Card(shape=MaterialTheme.shapes.large,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(c.symbol,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
            CompactTradePrices(c.preferredEntry, null, null)
            Text("Research only · no confirmed target or stop",style=MaterialTheme.typography.labelSmall)
            Text("Latest EOD move · "+(dailyMovePct?.let{String.format(Locale.US,"%+.2f%%",it)}?:"unavailable"),
                style=MaterialTheme.typography.labelSmall,
                color=when{dailyMovePct==null->MaterialTheme.colorScheme.onSurfaceVariant;dailyMovePct>0.05->MaterialTheme.colorScheme.primary;dailyMovePct< -0.05->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant})
            DisclosureSection("details",initiallyExpanded=false) {
            if(singleShadow)Text("SINGLE-REBOUND SHADOW · not an executable BUY",style=MaterialTheme.typography.labelSmall)
            if(c.companyName.isNotBlank() && !c.companyName.equals(c.symbol,true))
                Text(c.companyName,style=MaterialTheme.typography.bodySmall)
            MarketCapBadge(c.marketCapCategory,null)
            DisclosureSection("candle evidence",initiallyExpanded=false) {
            Text("Latest candle: ${c.currentCandlePattern?.replace('_',' ') ?: "OHLC evidence unavailable"} · prior bullish shapes: ${c.reactions.count{com.multify.traderpro.engine.AdaptiveLowCandleEvidence.bullish(it.candlePattern)}}/${c.reactions.size}",
                style=MaterialTheme.typography.bodySmall)
            Text("Candle patterns are shadow evidence, not an entry trigger or a new veto.",style=MaterialTheme.typography.labelSmall)

            }
            Text(
                "${if(c.phase=="IN_ENTRY_ZONE")"IN HISTORICAL WATCH ZONE" else "APPROACHING SUPPORT — NOT IN ENTRY ZONE"} · ${c.months}M",
                style=MaterialTheme.typography.labelMedium,
                color=if(c.phase=="IN_ENTRY_ZONE")MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Research entry reference ${price(c.preferredEntry)}",
                fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
            Text("Historical support watch range ${price(c.entryLow)}–${price(c.entryHigh)}",
                style=MaterialTheme.typography.bodyMedium)
            Text(
                "Latest ${c.asOfDay} close ${price(c.latestClose)} · ${String.format(Locale.US,"%.2f%%",c.distanceAboveSupportPct)} above historical support ${price(c.supportPrice)}",
                style=MaterialTheme.typography.bodySmall
            )
            DisclosureSection("support and valuation evidence",initiallyExpanded=false) {
            Text(
                "${c.reactions.size} separate prior rebounds · median +${String.format(Locale.US,"%.2f%%",c.medianHistoricalReboundPct)} within ${String.format(Locale.US,"%.1f",c.medianSessionsToRebound)} sessions · recent descent ${String.format(Locale.US,"%.2f%%",c.approachDrawdown10Pct)} from 10-day peak",
                style=MaterialTheme.typography.bodySmall
            )
            Text(
                "Nifty ${c.niftyRegime} ${pc(c.niftyEodPct)} · ${c.sectorIndexName?:c.sector?:"Sector unclassified"} ${c.sectorRegime} ${pc(c.sectorEodPct)}",
                style=MaterialTheme.typography.bodySmall
            )
            Text(
                "NSE P/E ${c.stockPe?.let{String.format(Locale.US,"%.2fx",it)}?:"unavailable"} · P/B unavailable · revenue/profit history unavailable",
                style=MaterialTheme.typography.labelSmall
            )

            }
            Text(
                "Historical breakdown reference ${price(c.historicalBreakReference)} — NOT a placed stop. No partial BUY or averaging orders are submitted by this tab.",
                style=MaterialTheme.typography.labelSmall
            )
            OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) {
                Text(if(expanded)"Hide historical evidence" else "Show previous rebound dates & indicators")
            }
            if(expanded) {
                Text("EMA9 ${c.ema9?.let(::price)?:"—"} · EMA20 ${c.ema20?.let(::price)?:"—"} · EMA50 ${c.ema50?.let(::price)?:"—"}",
                    style=MaterialTheme.typography.bodySmall)
                Text(
                    "RSI14 ${c.rsi14?.let{String.format(Locale.US,"%.1f",it)}?:"—"} · ATR14 ${c.atr14?.let(::price)?:"missing OHLC"} · today's volume / 20D avg ${c.volumeTo20Day?.let{String.format(Locale.US,"%.2fx",it)}?:"—"}",
                    style=MaterialTheme.typography.bodySmall
                )
                Text("Recorded candle reversal evidence: ${c.candleCoverage} of ${c.reactions.size} prior lows have full OHLC. Blank older candles await bounded after-hours backfill.",
                    style=MaterialTheme.typography.labelSmall)
                c.reactions.forEach{touch->
                    Text(
                        "${touch.lowDay} · support ${price(touch.supportLow)} · subsequent max EOD close +${String.format(Locale.US,"%.2f%%",touch.reboundPctFromLow)} · first +5% close ${touch.sessionsToRebound} sessions later · candle ${touch.candlePattern?.replace('_',' ') ?: "unavailable"} · P/E at time unavailable · RSI ${touch.rsi14AtLow?.let{String.format(Locale.US,"%.1f",it)}?:"—"} · volume ${touch.volumeToPrior20?.let{String.format(Locale.US,"%.2fx",it)}?:"—"}",
                        style=MaterialTheme.typography.labelSmall
                    )
                }
                Text(
                    "Historical observations include no contemporaneous verified fundamentals at prior lows. EOD high/low order, intraday fill prices, split adjustments and next-session direction are not inferred.",
                    style=MaterialTheme.typography.labelSmall
                )
            }
            }
        }
    }
}

@Composable
private fun MarketCapBadge(category: String, rank: Int?) {
    val scheme = MaterialTheme.colorScheme
    val (label, background, foreground) = when (category) {
        "LARGE_CAP" -> Triple("LARGE CAP", scheme.primaryContainer, scheme.onPrimaryContainer)
        "MID_CAP" -> Triple("MID CAP", scheme.secondaryContainer, scheme.onSecondaryContainer)
        "SMALL_CAP" -> Triple("SMALL CAP", scheme.tertiaryContainer, scheme.onTertiaryContainer)
        else -> Triple("UNCLASSIFIED", scheme.surfaceVariant, scheme.onSurfaceVariant)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = foreground
    ) {
        Text(
            if (rank != null && category != "UNCLASSIFIED") "$label · #$rank" else label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ResearchNotice(title: String, subtitle: String) {
    Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            Text(subtitle,style=MaterialTheme.typography.bodySmall)
        }
    }
}
