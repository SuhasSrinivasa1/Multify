package com.multify.traderpro.data.logging

import android.content.Context
import android.os.Process
import com.google.gson.GsonBuilder
import com.multify.traderpro.engine.FixedMarketDiscoveryCandidate
import com.multify.traderpro.engine.FixedRollingMarketSample
import com.multify.traderpro.engine.FixedRollingFiveMinuteResearchPolicy
import com.multify.traderpro.engine.FixedSampledOutcomeResearchPolicy
import com.multify.traderpro.engine.FixedSampledRecommendation
import com.multify.traderpro.engine.FixedSampledQuote
import com.multify.traderpro.data.repository.FixedRecommendationRecord
import com.multify.traderpro.data.repository.FixedScanObservation
import org.json.JSONObject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Compact, deterministic reversible read-only market snapshots.
 * LTP means last TRADED price as returned by the broker, not NSE indicative
 * auction equilibrium or exchange-time validated bid/ask. No volume can be
 * derived from this endpoint.
 */
internal object FixedMarketPathCodec {
    fun pack(prices: Map<String, Double>): String = prices.entries.asSequence()
        .filter { (symbol, px) ->
            symbol.matches(Regex("[A-Za-z0-9&._-]{1,32}")) && px.isFinite() && px > 0.0
        }
        .sortedBy { it.key }
        .joinToString("|") { (symbol, px) -> "${symbol.uppercase(Locale.US)}~${px}" }

    fun unpack(packed: String): Map<String, Double> = buildMap {
        for (part in packed.split('|')) {
            val i = part.lastIndexOf('~')
            if (i <= 0 || i >= part.lastIndex) continue
            val symbol = part.substring(0, i)
            val price = part.substring(i + 1).toDoubleOrNull() ?: continue
            if (symbol.matches(Regex("[A-Z0-9&._-]{1,32}")) &&
                price.isFinite() && price > 0.0) put(symbol, price)
        }
    }
}

/**
 * SHADOW-ONLY archive of every completed official full-NSE discovery LTP
 * sweep plus one separate pre-open research pass. Captures previously
 * ignored movers, scans, and ranking without ANY extra broker API calls.
 *
 * O(1) on the critical scanner thread: enqueue immutable references only.
 * Packing, JSON, sorting and disk writes execute on a single low-priority
 * bounded thread. If overloaded, evidence is dropped, NEVER a trade delayed.
 *
 * Rolling limits intentionally prioritize current sessions; export each
 * trading day before older segments rotate. Export counters reveal losses.
 */
@Singleton
class FixedMarketPathTelemetry @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dir = File(context.filesDir, "fixed_market_path_telemetry").apply { mkdirs() }
    private val current = File(dir, "fixed_market_path.jsonl")
    private val lock = Any()
    // This ring is shadow-only. It neither changes the persisted Fixed baseline
    // nor schedules additional requests. All access is on the telemetry worker.
    private val rollingSnapshots = java.util.ArrayDeque<FixedRollingMarketSample>()
    private val researchPrefs = context.getSharedPreferences("fixed_rolling_research_v8320", Context.MODE_PRIVATE)
    private val gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
    private val dropped = AtomicLong(0L)
    private val written = AtomicLong(0L)
    private val queued = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(QUEUE_CAPACITY),
        { action ->
            Thread(action, "fixed-market-path-shadow").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        },
        { _, _ -> dropped.incrementAndGet() }
    )

    fun tryRecord(
        date: String,
        phase: String,
        scanStartedAtMs: Long,
        sweepCompletedAtMs: Long,
        prices: Map<String, Double>,
        universeCount: Int,
        previousLtps: Map<String, Double> = emptyMap(),
        sessionOpenLtps: Map<String, Double> = emptyMap(),
        selected: List<FixedMarketDiscoveryCandidate> = emptyList(),
        baselineReady: Boolean = false,
        source: String = "GROWW_BULK_LTP_CLIENT"
    ) {
        val queuedAtMs = System.currentTimeMillis()
        queued.execute {
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val packed = FixedMarketPathCodec.pack(prices)
                val completeMarketSample =
                    phase == "OFFICIAL_FIXED_MARKET_WIDE_DISCOVERY" &&
                        universeCount > 0 && prices.size * 100L >= universeCount * 80L
                val sample = if (completeMarketSample)
                    FixedRollingFiveMinuteResearchPolicy.study(
                        sweepCompletedAtMs, prices, rollingSnapshots.toList(),
                        selected.map { it.symbol })
                else null
                if (completeMarketSample) {
                    rollingSnapshots.addLast(FixedRollingMarketSample(sweepCompletedAtMs, prices))
                    while (rollingSnapshots.isNotEmpty() &&
                        sweepCompletedAtMs - rollingSnapshots.peekFirst().atMs >
                            FixedRollingFiveMinuteResearchPolicy.MAX_LOOKBACK_MS) {
                        rollingSnapshots.removeFirst()
                    }
                }
                val firstObservedAtMs = if (completeMarketSample) {
                    val sameDay = researchPrefs.getString("first_date", "") == date
                    val old = if (sameDay) researchPrefs.getLong("first_at_ms", 0L) else 0L
                    if (old > 0L) old else {
                        researchPrefs.edit().putString("first_date", date)
                            .putLong("first_at_ms", sweepCompletedAtMs).apply()
                        sweepCompletedAtMs
                    }
                } else if (researchPrefs.getString("first_date", "") == date)
                    researchPrefs.getLong("first_at_ms", 0L)
                else 0L
                val isPre0930Session = runCatching {
                    val ist = java.time.Instant.ofEpochMilli(sweepCompletedAtMs)
                        .atZone(java.time.ZoneId.of("Asia/Kolkata"))
                    ist.toLocalTime() >= java.time.LocalTime.of(9, 15) &&
                        ist.toLocalTime() < java.time.LocalTime.of(9, 30)
                }.getOrDefault(false)
                val upDown = prices.entries.asSequence().mapNotNull { (symbol, px) ->
                    sessionOpenLtps[symbol]?.takeIf { it > 0.0 && it.isFinite() }
                        ?.let { open -> (px / open - 1.0) * 100.0 }
                }.toList()
                val row = mapOf(
                    "schema" to "fixed_market_path_v1",
                    "source" to "READ_ONLY_NO_TRADING",
                    "date_ist" to date,
                    "phase" to phase,
                    "scan_started_at_ms" to scanStartedAtMs,
                    "sweep_completed_at_ms" to sweepCompletedAtMs,
                    "shadow_queued_at_ms" to queuedAtMs,
                    "shadow_written_at_ms" to System.currentTimeMillis(),
                    "broker_source" to source,
                    "reference_time_is_exchange_timestamp" to false,
                    "bulk_quote_has_volume" to false,
                    "preopen_iep_verified" to false,
                    "first_observed_sweep_at_ms_research" to firstObservedAtMs.takeIf { it > 0L },
                    "baseline_is_true_nse_0915_open" to false,
                    "opening_0915_0930_window" to isPre0930Session,
                    "completed_today_15m_opening_bar_available" to !isPre0930Session,
                    "rolling_five_minute_research" to mapOf(
                        "enabled" to true,
                        "trade_or_fixed_ranking_effect" to false,
                        "uses_additional_broker_calls" to false,
                        "available" to (sample?.available == true),
                        "reference_at_ms" to sample?.referenceAtMs,
                        "lookback_ms" to sample?.lookbackMs,
                        "symbols_compared" to (sample?.measuredCount ?: 0),
                        "top_30_movers" to (sample?.topMovers ?: emptyList<Any>()),
                        "existing_ranked_candidates" to (sample?.selectedCandidates ?: emptyList<Any>())
                    ),
                    "universe_count" to universeCount,
                    "sample_count" to prices.size,
                    "valid_price_count" to packed.count { it == '~' },
                    "baseline_ready_for_fixed" to baselineReady,
                    "relative_to_first_sweep_counts" to mapOf(
                        "up" to upDown.count { it > 0.0 },
                        "down" to upDown.count { it < 0.0 },
                        "flat" to upDown.count { it == 0.0 },
                        "known" to upDown.size,
                        "baseline_is_first_observed_sweep_not_verified_open" to true
                    ),
                    "selected_premarket_or_fixed_candidates" to selected.mapIndexed { index, row ->
                        mapOf(
                            "rank" to index + 1,
                            "symbol" to row.symbol,
                            "broker_ltp" to row.ltp,
                            "pulse_since_previous_sweep_pct" to row.pulsePct,
                            "since_first_sweep_pct" to row.sessionPct,
                            "selection_score" to row.score,
                            "five_minute_change_pct_shadow" to sample?.selectedCandidates
                                ?.firstOrNull { it.symbol == row.symbol }?.changePct,
                            "five_minute_positive_90second_nonpositive_shadow" to sample
                                ?.selectedCandidates?.firstOrNull { it.symbol == row.symbol }
                                ?.let { five -> five.changePct > 0.0 && row.pulsePct <= 0.0 },
                            "five_minute_minus_90second_change_pct_shadow" to sample
                                ?.selectedCandidates?.firstOrNull { it.symbol == row.symbol }
                                ?.let { five -> five.changePct - row.pulsePct },
                            "not_a_fixed_selection_or_buy_gate" to true
                        )
                    },
                    "full_market_ltp_packed_format" to "SYMBOL~LTP|SYMBOL~LTP",
                    "full_market_ltp_packed" to packed,
                    "used_for_trading" to false
                )
                val line = gson.toJson(row) + "\n"
                synchronized(lock) {
                    rotateIfNeeded(line.toByteArray(Charsets.UTF_8).size.toLong())
                    current.appendText(line)
                    written.incrementAndGet()
                }
            }.onFailure { dropped.incrementAndGet() }
        }
    }


    /**
     * User-triggered export analysis from the ALREADY RECORDED full-NSE LTP path.
     * No broker I/O, no trade scoring, no assumption of intrabar high/low or fills.
     */
    internal fun exportSampledOutcomeStudy(
        recommendations: List<FixedRecommendationRecord>,
        tierObservations: List<FixedScanObservation>,
        workingRangeRows: List<com.multify.traderpro.data.network.WorkingRangeRecommendationDto> = emptyList(),
        publicationAnchors:Map<Long,Long> = emptyMap()
    ): Map<String, Any?> {
        runCatching { queued.submit {}.get(10, TimeUnit.SECONDS) }
        val valid = recommendations.asSequence()
            .filter { it.entryPrice.isFinite() && it.entryPrice > 0.0 && it.generatedAtMs > 0L &&
                publicationAnchors[it.id]?.let{at->at>=it.generatedAtMs}==true }
            .sortedByDescending { it.generatedAtMs }.take(1_500)
            .map { FixedSampledRecommendation(
                id = it.id.toString(), symbol = it.symbol.uppercase(Locale.US),
                generatedAtMs = it.generatedAtMs, entryPrice = it.entryPrice,
                fullTargetPct = it.targetPct,actualPublicationAtMs=publicationAnchors[it.id]) }
            .toList()
        val bySymbol = valid.groupBy { it.symbol }
        val rangeRows = workingRangeRows.filter {
            it.confirmedAtMs > 0L && it.entryPrice.isFinite() && it.entryPrice > 0.0
        }.sortedByDescending { it.confirmedAtMs }.take(1_500)
        val rangeBySymbol = rangeRows.groupBy { it.symbol.uppercase(Locale.US) }
        val rangePaths = mutableMapOf<Pair<String, Long>,
            MutableList<com.multify.traderpro.engine.WorkingRangeP3OutcomePolicy.Sample>>()
        val postPublish = linkedMapOf<String, MutableList<FixedSampledQuote>>()
        var latestCompleteAtMs = 0L
        val paths = (ARCHIVE_COUNT downTo 1).map { File(dir, "fixed_market_path.${it}.jsonl") } + current
        for (file in paths) {
            if (!file.isFile) continue
            file.forEachLine { line ->
                if (line.length > MAX_RESEARCH_LINE_CHARS) return@forEachLine
                val obj = runCatching { JSONObject(line) }.getOrNull() ?: return@forEachLine
                if (obj.optString("phase") != "OFFICIAL_FIXED_MARKET_WIDE_DISCOVERY") return@forEachLine
                if (obj.optInt("sample_count", 0) < 1_000) return@forEachLine
                val atMs = obj.optLong("sweep_completed_at_ms")
                if (atMs <= 0L) return@forEachLine
                latestCompleteAtMs = maxOf(latestCompleteAtMs, atMs)
                val prices = FixedMarketPathCodec.unpack(obj.optString("full_market_ltp_packed"))
                val sweepStart = obj.optLong("scan_started_at_ms")
                val universe = obj.optInt("universe_count")
                val covered = obj.optInt("valid_price_count")
                if (universe > 0 && covered.toDouble() / universe >= 0.85 &&
                    sweepStart > 0L && atMs >= sweepStart) {
                    for ((symbol, records) in rangeBySymbol) {
                        val price = prices[symbol] ?: continue
                        for (row in records) {
                            if (sweepStart <= row.confirmedAtMs ||
                                atMs > row.confirmedAtMs + 60L * 60_000L) continue
                            rangePaths.getOrPut(symbol to row.confirmedAtMs) { mutableListOf() }.add(
                                com.multify.traderpro.engine.WorkingRangeP3OutcomePolicy.Sample(
                                    sweepStart, atMs, price))
                        }
                    }
                }
                for ((symbol, records) in bySymbol) {
                    val price = prices[symbol] ?: continue
                    for (r in records) {
                        val pub=r.actualPublicationAtMs?:continue
                        if (!com.multify.traderpro.engine.PublicationOutcomeEvidencePolicy.acceptsBroadProxy(pub,sweepStart,atMs) ||
                            atMs > pub + 60L * 60_000L) continue
                        postPublish.getOrPut(r.id) { mutableListOf() }
                            .add(FixedSampledQuote(atMs, price))
                    }
                }
            }
        }
        val window = FixedSampledOutcomeResearchPolicy.report(
            valid, postPublish, latestCompleteAtMs,publicationAnchored=true)
        // Read-only source reconciliation. Recommendation high-water can use a
        // different quote schedule; full-market LTP samples begin only after the
        // conservative 90-second delay. Differences are evidence, not a bug
        // verdict, and NEVER replace the production recommendation tracker.
        val trackersById = recommendations.associateBy { it.id.toString() }
        val pricePathReconciliation = valid.take(250).map { row ->
            val tracker = trackersById[row.id]
            val path = postPublish[row.id].orEmpty().filter {
                it.price.isFinite() && it.price > 0.0
            }
            val highestSample = path.maxByOrNull { it.price }
            val sampledMfePct = highestSample?.let {
                (it.price / row.entryPrice - 1.0) * 100.0
            }
            val trackerMfePct = tracker?.maxFavourablePct
            val differencePctPoints = if (sampledMfePct != null && trackerMfePct != null)
                sampledMfePct - trackerMfePct else null
            mapOf(
                "recommendation_id" to row.id,
                "symbol" to row.symbol,
                "entry_reference" to row.entryPrice,
                "publication_at_ms" to row.actualPublicationAtMs,
                "recommendation_tracker_mfe_pct" to trackerMfePct,
                "sampled_full_market_ltp_mfe_pct" to sampledMfePct,
                "difference_pct_points" to differencePctPoints,
                "sample_count" to path.size,
                "first_sample_at_ms" to path.minOfOrNull { it.atMs },
                "last_sample_at_ms" to path.maxOfOrNull { it.atMs },
                "sampled_peak_at_ms" to highestSample?.atMs,
                "sampled_peak_price" to highestSample?.price,
                "observation_windows_not_equivalent" to true,
                "not_an_intrabar_high_or_realized_trade" to true
            )
        }
        // These are PRIMARY observations after an earlier same-stock publication,
        // NOT proof that the publication engine suppressed an otherwise valid new event.
        val earliestBySymbol = recommendations.groupBy { it.symbol.uppercase(Locale.US) }
        val repeated = tierObservations.asSequence()
            .filter { it.qualityTier == "PRIMARY" && it.publishEligible && it.executionEligible }
            .filter { row -> earliestBySymbol[row.symbol.uppercase(Locale.US)]
                ?.any { prior -> prior.generatedAtMs < row.scanAtMs } == true }
            .sortedByDescending { it.scanAtMs }
            .take(250).map { row ->
                mapOf(
                    "symbol" to row.symbol,
                    "scan_at_ms" to row.scanAtMs,
                    "observed_price" to row.observedPrice,
                    "prior_publication_exists" to true,
                    "not_proof_of_suppressed_trade" to true
                )
            }.toList()
        return mapOf(
            "sampled_target_hit_maturity" to window,
            "unknown_publication_events_excluded" to recommendations.count{publicationAnchors[it.id]==null},
            "broad_sweep_provisional_not_per_symbol_request_time" to true,
            "price_path_reconciliation" to mapOf(
                "schema" to "fixed_price_path_reconciliation_v906",
                "source" to "READ_ONLY_EXISTING_RECOMMENDATIONS_AND_SAMPLED_LTP",
                "non_identical_observation_windows" to true,
                "original_tracker_not_overwritten" to true,
                "additional_broker_calls" to 0,
                "cases" to pricePathReconciliation
            ),
            "subsequent_primary_observations" to mapOf(
                "source" to "RECORDED_PRIMARY_AFTER_EARLIER_PUBLICATION",
                "not_proof_of_suppressed_or_executable_trade" to true,
                "sample_limit" to 250,
                "cases" to repeated),
            "working_range_p3_matched_horizons" to mapOf(
                "schema" to "working_range_p3_outcome_v1",
                "research_only" to true,
                "additional_broker_calls" to 0,
                "original_tracker_not_overwritten" to true,
                "entry_anchor" to "ACTUAL_CONFIRMATION_CLIENT_TIME_NOT_FILL",
                "sample_clock" to "FULL_SWEEP_START_AFTER_CONFIRMATION_END_OBSERVATION",
                "maturity_requires_sample_within_3m_of_horizon" to true,
                "rows" to rangeRows.map { row ->
                    val path = rangePaths[row.symbol.uppercase(Locale.US) to row.confirmedAtMs].orEmpty()
                    val horizonRows=listOf(15,30,60).map { horizon ->
                        com.multify.traderpro.engine.WorkingRangeP3OutcomePolicy.study(
                            row.confirmedAtMs,row.entryPrice,row.targetPct,row.researchStopPct,path,horizon)
                    }
                    val independent=horizonRows.last()["first_touch_sampled"]
                    val tracker=when(row.state){
                        "TARGET_FIRST_SAMPLED","TARGET_HIT_SAMPLED"->"TARGET_FIRST"
                        "STOP_FIRST_SAMPLED"->"STOP_FIRST"
                        else->"UNRESOLVED"
                    }
                    mapOf(
                        "symbol" to row.symbol,
                        "confirmed_at_ms" to row.confirmedAtMs,
                        "independent_60m_sampled_first_touch" to independent,
                        "tracker_first_touch" to tracker,
                        "tracker_independent_disagreement" to (independent in setOf("TARGET_FIRST","STOP_FIRST")&&independent!=tracker),
                        "independent_path_provisional_not_per_symbol_tick_time" to true,
                        "entry_price" to row.entryPrice,
                        "target_pct" to row.targetPct,
                        "stop_pct" to row.researchStopPct,
                        "original_tracker_state" to row.state,
                        "original_tracker_last_observed_at_ms" to row.lastObservedAtMs,
                        "horizons" to horizonRows
                    )
                }
            ),
            "fixed_production_decisions_affected" to false,
            "additional_broker_calls" to 0
        )
    }

    fun writtenCount(): Long = written.get()
    fun droppedCount(): Long = dropped.get()
    fun queuedCount(): Int = queued.queue.size

    /** User-triggered diagnostic export only; not on the Fixed order path. */
    fun appendExportEntry(zip: ZipOutputStream) {
        runCatching { queued.submit {}.get(10, TimeUnit.SECONDS) }
        zip.putNextEntry(ZipEntry("fixed_market_path.jsonl"))
        synchronized(lock) {
            for (i in ARCHIVE_COUNT downTo 1) {
                val archive = File(dir, "fixed_market_path.${i}.jsonl")
                if (archive.exists()) archive.inputStream().use { it.copyTo(zip) }
            }
            if (current.exists()) current.inputStream().use { it.copyTo(zip) }
        }
        zip.closeEntry()
    }

    private fun rotateIfNeeded(incoming: Long) {
        if (!current.exists() || current.length() + incoming <= MAX_FILE_BYTES) return
        File(dir, "fixed_market_path.${ARCHIVE_COUNT}.jsonl").delete()
        for (i in ARCHIVE_COUNT - 1 downTo 1) {
            val older = File(dir, "fixed_market_path.${i}.jsonl")
            if (older.exists()) older.renameTo(File(dir, "fixed_market_path.${i + 1}.jsonl"))
        }
        current.renameTo(File(dir, "fixed_market_path.1.jsonl"))
    }

    companion object {
        private const val MAX_RESEARCH_LINE_CHARS = 300_000
        private const val QUEUE_CAPACITY = 12
        private const val MAX_FILE_BYTES = 20L * 1024L * 1024L
        private const val ARCHIVE_COUNT = 3
    }
}
