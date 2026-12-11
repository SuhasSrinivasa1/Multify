package com.multify.traderpro.data.logging

import android.content.Context
import android.os.Process
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.multify.traderpro.engine.FixedMultifyFactorFamilies
import com.multify.traderpro.engine.FixedStrategyEvaluation
import com.multify.traderpro.data.network.QuotePayload
import com.multify.traderpro.data.network.FixedQuoteTimingRegistry
import com.multify.traderpro.engine.FixedMarketQualityShadowPolicy
import com.multify.traderpro.engine.FixedIntradayPatternResearchPolicy
import com.multify.traderpro.engine.FixedWorkingRangeShadowPolicy
import com.multify.traderpro.engine.FixedMomentumContinuationShadowPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SHADOW-ONLY evidence stream, intentionally isolated from the Fixed scanner and trading executor.
 * The scanner enqueues an existing immutable evaluation reference; no scoring, JSON serialization,
 * file I/O, additional market requests, blocking waits or suspensions run on the Fixed path.
 * A full queue drops diagnostics rather than slowing Fixed. Do not read these rows as BUY decisions.
 */
@Singleton
class FixedFactorTelemetry @Inject constructor(@ApplicationContext context: Context) {
    private val dir = File(context.filesDir, "fixed_factor_telemetry").apply { mkdirs() }
    private val current = File(dir, "fixed_factor_snapshots.jsonl")
    private val lock = Any()
    private val gson: Gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
    private val dropped = AtomicLong(0)
    private val written = AtomicLong(0)
    private val evictedRowsThisProcess = AtomicLong(0)
    private val importedRowsThisProcess = AtomicLong(0)
    private val executor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(QUEUE_CAPACITY),
        { runnable -> Thread(runnable, "fixed-factor-shadow-writer").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        } },
        { _, _ -> dropped.incrementAndGet() }
    )

    fun tryRecord(
        symbol: String, evaluation: FixedStrategyEvaluation, scanStartedAtMs: Long,
        rawQuote: QuotePayload? = null, quoteCapturedAtMs: Long? = null
    ) {
        // Keep the entire calling-thread path O(1). Heavy transformation takes place only in worker.
        val completedAtMs = System.currentTimeMillis()
        // Capture the HTTP timing association BEFORE the asynchronous writer queue
        // can delay this row or another worker can overwrite the symbol's last quote.
        val correlatedHttp = FixedQuoteTimingRegistry.closestCompletedQuote(
            symbol, scanStartedAtMs, quoteCapturedAtMs ?: completedAtMs)
        executor.execute {
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val row = buildEvidence(symbol, evaluation, scanStartedAtMs, completedAtMs,
                    rawQuote, quoteCapturedAtMs, correlatedHttp)
                val jsonl = gson.toJson(row) + "\n"
                synchronized(lock) {
                    rotateIfNecessary(jsonl.toByteArray(Charsets.UTF_8).size.toLong())
                    current.appendText(jsonl)
                    written.incrementAndGet()
                }
            }.onFailure { dropped.incrementAndGet() }
        }
    }

    /** Raw 40-factor rows are calculated off-thread from the *already evaluated* Fixed features. */
    internal fun buildEvidence(
        symbol: String,
        e: FixedStrategyEvaluation,
        scanStartedAtMs: Long,
        completedAtMs: Long,
        rawQuote: QuotePayload? = null,
        quoteCapturedAtMs: Long? = null,
        quoteHttpTiming: FixedQuoteTimingRegistry.Sample? = null
    ): Map<String, Any?> {
        val f = e.features
        // The factor raw/score values are invariant to market breadth; the market-regime-weighted
        // family consensus from the live ranking is NOT reconstructed or claimed here.
        val model = FixedMultifyFactorFamilies.evaluate(e, "BREADTH_NEUTRAL")
        val quoteNetwork = quoteHttpTiming ?: FixedQuoteTimingRegistry.closestCompletedQuote(
            symbol, scanStartedAtMs, quoteCapturedAtMs ?: completedAtMs)
        val quality = FixedMarketQualityShadowPolicy.assess(rawQuote)
        val atr = f.atr14?.takeIf { it.isFinite() && it > 0.0 }
        fun clean(v: Double?): Double? = v?.takeIf { it.isFinite() }
        return mapOf(
            "schema" to "fixed_factor_v1",
            "source" to "SHADOW_ONLY_NOT_FOR_TRADING",
            "snapshot_key" to "${scanStartedAtMs}|${symbol.uppercase()}",
            "symbol" to symbol.uppercase(),
            "scan_started_at_ms" to scanStartedAtMs,
            "evaluation_completed_at_ms" to completedAtMs,
            "evaluation_time_utc" to Instant.ofEpochMilli(completedAtMs).toString(),
            "candle_interval_minutes" to 15,
            "factor_count" to model.factors.size,
            "market_regime_for_factor_raw_scores" to "BREADTH_NEUTRAL_REFERENCE",
            "market_regime_for_live_ranking" to "NOT_CAPTURED_IN_EVALUATION",
            "strategy" to e.strategy,
            "regime" to e.regime,
            "confidence" to clean(e.confidence),
            "directional_score" to clean(e.directionalScore),
            "quote_age_ms" to null, // The provider has no quote/source timestamp.
            "quote_captured_at_ms" to quoteCapturedAtMs,
            "quote_client_network_timing" to quoteNetwork?.let {
                mapOf("request_started_at_ms" to it.requestStartedAtMs,
                    "http_response_received_at_ms" to it.responseReceivedAtMs,
                    "http_duration_ms" to it.networkElapsedMs, "http_status" to it.httpStatus,
                    "attribution" to "MATCHED_CLIENT_RESPONSE_BEST_EFFORT",
                    "provider_market_data_age_ms" to null)
            },
            "market_quality_shadow" to mapOf(
                "not_a_trading_gate" to true,
                "book_status" to quality.bookStatus, "bid" to quality.bid, "ask" to quality.ask,
                "bid_ask_spread_bps" to quality.observedSpreadBps,
                "day_traded_shares" to quality.dayTradedShares,
                "estimated_traded_value_rupees_not_reported_turnover" to quality.estimatedTradedValueRupees,
                "broker_quote_day_high" to quality.quoteDayHigh,
                "broker_reported_day_change_pct" to quality.brokerReportedDayChangePct,
                "distance_from_broker_quote_high_pct" to quality.distanceFromQuoteDayHighPct,
                "warning_labels" to quality.warnings
            ),
            "raw_quote" to FixedQuoteTelemetryPolicy.capture(rawQuote),
            "features" to mapOf(
                "ltp" to clean(f.ltp), "bid" to clean(f.bid), "ask" to clean(f.ask),
                "spread_bps" to clean(f.spreadBps), "order_book_imbalance" to clean(f.orderBookImbalance),
                "day_change_pct" to clean(f.dayChangePct), "market_cap" to clean(f.marketCap),
                "range52_position" to clean(f.range52Position),
                "vwap" to clean(f.vwap), "ema9" to clean(f.ema9), "ema20" to clean(f.ema20),
                "ema50" to clean(f.ema50), "ema9_slope" to clean(f.ema9Slope),
                "ema20_slope" to clean(f.ema20Slope), "vwap_slope" to clean(f.vwapSlope),
                "macd_histogram_slope" to clean(f.macdHistogramSlope), "rsi_slope" to clean(f.rsiSlope),
                "volume_acceleration" to clean(f.volumeAcceleration),
                "green_volume_share" to clean(f.greenVolumeShare),
                "structure_score" to clean(f.structureScore),
                "session_high_distance_pct" to clean(f.sessionHighDistancePct),
                "session_low_distance_pct" to clean(f.sessionLowDistancePct),
                "atr14" to clean(f.atr14), "rsi14" to clean(f.rsi14),
                "bollinger_width" to clean(f.bollWidth), "macd_histogram" to clean(f.macdHistogram),
                "trend_slope_atr" to clean(f.trendSlopeAtr), "rvol" to clean(f.rvol),
                "donchian_high" to clean(f.donchianHigh), "donchian_low" to clean(f.donchianLow),
                "orb5_high" to clean(f.orb5High), "orb5_low" to clean(f.orb5Low),
                "orb15_high" to clean(f.orb15High), "orb15_low" to clean(f.orb15Low),
                "last_open" to clean(f.lastOpen), "last_high" to clean(f.lastHigh),
                "last_low" to clean(f.lastLow), "last_close" to clean(f.lastClose),
                "prev_open" to clean(f.prevOpen), "prev_high" to clean(f.prevHigh),
                "prev_low" to clean(f.prevLow), "prev_close" to clean(f.prevClose)
            ),
            "intraday_pattern_research" to FixedIntradayPatternResearchPolicy.analyse(
                e, model, quoteCapturedAtMs ?: completedAtMs),
            "working_range_shadow_v9017" to FixedWorkingRangeShadowPolicy.observe(
                e, quoteCapturedAtMs ?: completedAtMs),
            "momentum_continuation_shadow_v9019" to FixedMomentumContinuationShadowPolicy.observe(e),
            "working_range_p3_shadow" to run {
                val observedAt = quoteCapturedAtMs ?: completedAtMs
                val at = Instant.ofEpochMilli(observedAt).atZone(java.time.ZoneId.of("Asia/Kolkata"))
                val close = at.toLocalDate().atTime(15, 30).atZone(at.zone).toInstant().toEpochMilli()
                val range = if (atr != null && f.lastHigh != null && f.lastLow != null)
                    clean((f.lastHigh - f.lastLow) / atr) else null
                com.multify.traderpro.engine.WorkingRangeP3ShadowPolicy.evaluate(
                    com.multify.traderpro.engine.WorkingRangeCandidatePolicy.inputs(
                        e, (close - observedAt) / 60_000.0),
                    f.rsiSlope, range, f.candles.lastOrNull()?.ts,
                    scanStartedAtMs, observedAt, quality.bookStatus)
            },
            // Quote quality is independent of 40 frozen feature inputs. Preserve
            // UNKNOWN rather than interpreting placeholder ask/spread=0 as liquidity.
            "validated_raw_book_shadow_v9019" to mapOf(
                "source" to "EXISTING_BROKER_QUOTE_NO_NEW_REQUEST",
                "ask" to quality.ask, "bid" to quality.bid,
                "spread_bps" to quality.observedSpreadBps,
                "book_status" to quality.bookStatus,
                "features_ask_placeholder_zero" to (f.ask == 0.0 && quality.ask == null),
                "features_spread_placeholder_zero" to (f.spreadBps == 0.0 && quality.observedSpreadBps == null),
                "shadow_only_no_scoring_changes" to true
            ),
            "diagnostic_metrics" to mapOf(
                "vwap_distance_atr" to if (atr != null) f.vwap?.let { clean((f.ltp - it) / atr) } else null,
                "ema9_ema20_separation_atr" to if (atr != null && f.ema9 != null && f.ema20 != null)
                    clean((f.ema9 - f.ema20) / atr) else null,
                "atr_pct" to if (f.ltp > 0.0 && atr != null) clean(atr / f.ltp * 100.0) else null,
                "session_high_proximity_pct" to clean(f.sessionHighDistancePct),
                "last_candle_range_atr" to if (atr != null && f.lastHigh != null && f.lastLow != null)
                    clean((f.lastHigh - f.lastLow) / atr) else null
            ),
            "votes" to e.votes.map { mapOf("name" to it.name, "score" to clean(it.score), "note" to it.note) },
            "factors" to model.factors.map { mapOf("name" to it.name, "family" to it.family,
                "raw" to clean(it.raw), "score" to clean(it.score)) },
            "families_unweighted_reference" to model.families.map { mapOf("name" to it.name,
                "score" to clean(it.score), "available_factors" to it.availableFactors,
                "total_factors" to it.totalFactors) },
            "candle_data_quality" to mapOf(
                "source" to "GROWW_15M_HISTORICAL",
                "last_bar_complete_verified" to true,
                "completion_basis" to "PARSED_BAR_TIME_AND_CLIENT_AS_OF_NOT_EXCHANGE_TIMESTAMP",
                "last_bar_may_still_be_forming" to false,
                "candle_timestamp_format" to "PARSED_EPOCH_OR_ISO_OFFSET",
                "numeric_epoch_like_timestamps" to f.candles.count { it.ts > 1_500_000_000L },
                "candle_count" to f.candles.size,
                "vwap_and_window_high_scope" to "CURRENT_SESSION_COMPLETED_BARS",
                "five_minute_opening_range_verified" to false,
                "alternate_5m_10m_candle_data_available_in_this_row" to false,
                "provider_quote_exchange_age_verified" to false,
                "do_not_infer_exact_peak_or_intrabar_volume" to true
            ),
            "recent_candles" to f.candles.takeLast(3).map { mapOf("ts" to it.ts, "open" to clean(it.open),
                "high" to clean(it.high), "low" to clean(it.low), "close" to clean(it.close),
                "volume" to clean(it.volume)) }
        )
    }

    /** User-initiated export may wait for the background queue; market scans never do. */
    fun appendExportEntry(zip: ZipOutputStream) {
        val queueBarrierCompleted = runCatching { executor.submit {}.get(3, TimeUnit.SECONDS) }.isSuccess
        val digest = MessageDigest.getInstance("SHA-256")
        var rows = 0L
        var bytes = 0L
        var unterminatedFiles = 0
        val metadata: Map<String, Any?>
        zip.putNextEntry(ZipEntry("fixed_factor_snapshots.jsonl"))
        synchronized(lock) {
            val files = (ARCHIVE_COUNT downTo 1).map {
                File(dir, "fixed_factor_snapshots.$it.jsonl")
            } + current
            for (file in files.filter { it.exists() }) {
                var last = -1
                val buffer = ByteArray(64 * 1024)
                file.inputStream().buffered().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        zip.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        bytes += n.toLong()
                        for (i in 0 until n) if (buffer[i] == 10.toByte()) rows++
                        last = buffer[n - 1].toInt() and 255
                    }
                }
                // An interrupted write may leave an unterminated record. Preserve
                // it for diagnosis without fusing it with the next archive row.
                if (last != -1 && last != 10) {
                    zip.write(10)
                    digest.update(10.toByte())
                    rows++
                    bytes++
                    unterminatedFiles++
                }
            }
            metadata = mapOf(
                "schema" to "fixed_factor_export_evidence_v1",
                "exported_jsonl_lines" to rows,
                "exported_bytes" to bytes,
                "sha256" to digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) },
                "writer_rows_this_process" to written.get(),
                "imported_rows_this_process" to importedRowsThisProcess.get(),
                "evicted_rows_this_process" to evictedRowsThisProcess.get(),
                "dropped_tasks_this_process" to dropped.get(),
                "queue_barrier_completed" to queueBarrierCompleted,
                "queued_tasks_at_snapshot" to executor.queue.size,
                "unterminated_source_files" to unterminatedFiles,
                "retention_max_bytes_approx" to MAX_BYTES_PER_FILE * (ARCHIVE_COUNT + 1),
                "retention_is_bounded" to true,
                "writer_counter_is_not_export_row_count" to true,
                "rows_may_include_prior_processes_and_restores" to true
            )
        }
        zip.closeEntry()
        zip.putNextEntry(ZipEntry("fixed_factor_export_evidence.json"))
        zip.write(gson.toJson(metadata).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    /** Only used during explicit learning ZIP restore; never imports live trading state. */
    fun importArchivedSnapshots(jsonl: String): Int {
        runCatching { executor.submit {}.get(3, TimeUnit.SECONDS) }
        var added = 0
        synchronized(lock) {
            val existing = HashSet<String>()
            for (i in ARCHIVE_COUNT downTo 1) {
                val file = File(dir, "fixed_factor_snapshots.$i.jsonl")
                if (file.exists()) file.forEachLine { line ->
                    runCatching { JsonParser.parseString(line).asJsonObject.get("snapshot_key")?.asString }
                        .getOrNull()?.let(existing::add)
                }
            }
            if (current.exists()) current.forEachLine { line ->
                runCatching { JsonParser.parseString(line).asJsonObject.get("snapshot_key")?.asString }
                    .getOrNull()?.let(existing::add)
            }
            jsonl.lineSequence().forEach { line ->
                if (line.length > MAX_ROW_CHARS || line.isBlank()) return@forEach
                val obj = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull()
                    ?: return@forEach
                if (obj.get("schema")?.asString != "fixed_factor_v1" ||
                    obj.get("source")?.asString != "SHADOW_ONLY_NOT_FOR_TRADING" ||
                    obj.get("factor_count")?.asInt != FixedMultifyFactorFamilies.FACTOR_COUNT ||
                    obj.getAsJsonArray("factors")?.size() != FixedMultifyFactorFamilies.FACTOR_COUNT)
                    return@forEach
                val key = obj.get("snapshot_key")?.asString ?: return@forEach
                if (key.length > 100 || !existing.add(key)) return@forEach
                rotateIfNecessary((line.length + 1).toLong())
                current.appendText(line + "\n")
                added++
                importedRowsThisProcess.incrementAndGet()
            }
        }
        return added
    }

    fun droppedCount(): Long = dropped.get()
    fun writtenCount(): Long = written.get()
    private fun rotateIfNecessary(incoming: Long) {
        if (!current.exists() || current.length() + incoming <= MAX_BYTES_PER_FILE) return
        val oldest = File(dir, "fixed_factor_snapshots.$ARCHIVE_COUNT.jsonl")
        if (oldest.exists()) {
            val oldRows = oldest.bufferedReader().useLines { it.count().toLong() }
            check(oldest.delete()) { "Cannot rotate oldest factor evidence file" }
            evictedRowsThisProcess.addAndGet(oldRows)
        }
        for (i in ARCHIVE_COUNT - 1 downTo 1) {
            val old = File(dir, "fixed_factor_snapshots.$i.jsonl")
            if (old.exists()) old.renameTo(File(dir, "fixed_factor_snapshots.${i + 1}.jsonl"))
        }
        current.renameTo(File(dir, "fixed_factor_snapshots.1.jsonl"))
    }

    companion object {
        private const val QUEUE_CAPACITY = 128
        private const val MAX_BYTES_PER_FILE = 12L * 1024L * 1024L
        private const val ARCHIVE_COUNT = 4
        private const val MAX_ROW_CHARS = 30_000
    }
}
