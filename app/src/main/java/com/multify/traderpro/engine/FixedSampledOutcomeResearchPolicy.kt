package com.multify.traderpro.engine

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Research-only: quotes are periodic last-traded-price samples, not candle highs,
 * executable fills, or proof of realised net gain. No inputs to production.
 */
internal data class FixedSampledRecommendation(
    val id: String,
    val symbol: String,
    val generatedAtMs: Long,
    val entryPrice: Double,
    val fullTargetPct: Double,
    val actualPublicationAtMs:Long?=null
)

internal data class FixedSampledQuote(val atMs: Long, val price: Double)

internal object FixedSampledOutcomeResearchPolicy {
    const val CONSERVATIVE_POST_SCAN_DELAY_MS = 90_000L
    private val horizons = listOf(15, 20, 30, 60)
    private val india = ZoneId.of("Asia/Kolkata")

    fun report(
        recommendations: List<FixedSampledRecommendation>,
        pricesByEvent: Map<String, List<FixedSampledQuote>>,
        lastCompleteSweepAtMs: Long,
        publicationAnchored:Boolean=false
    ): Map<String, Any?> {
        fun anchor(r:FixedSampledRecommendation)=if(publicationAnchored) r.actualPublicationAtMs?:Long.MAX_VALUE else r.generatedAtMs
        fun after(r:FixedSampledRecommendation,at:Long)=if(publicationAnchored) at>anchor(r) else at>=anchor(r)+CONSERVATIVE_POST_SCAN_DELAY_MS
        val eligible=if(publicationAnchored)recommendations.filter{it.actualPublicationAtMs?.let{p->p>=it.generatedAtMs}==true}else recommendations
        val windows = horizons.map { minutes ->
            val horizonMs = minutes * 60_000L
            val matured = eligible.filter {
                lastCompleteSweepAtMs >= anchor(it) + horizonMs
            }
            val observed = matured.mapNotNull { row ->
                if (row.entryPrice <= 0.0 || !row.entryPrice.isFinite()) return@mapNotNull null
                val samples = pricesByEvent[row.id].orEmpty().filter {
                    after(row,it.atMs) &&
                        it.atMs <= anchor(row) + horizonMs &&
                        it.price.isFinite() && it.price > 0.0
                }
                if (samples.isEmpty() || (publicationAnchored &&
                    samples.none{it.atMs>=anchor(row)+horizonMs-180_000L})) null else {
                    val maxGain = samples.maxOf { (it.price / row.entryPrice - 1.0) * 100.0 }
                    val time = Instant.ofEpochMilli(anchor(row)).atZone(india).toLocalTime()
                    val group = when {
                        time >= LocalTime.of(9,15) && time < LocalTime.of(9,30) -> "OPENING_0915_0930"
                        time < LocalTime.of(11,0) -> "MORNING_AFTER_0930"
                        time < LocalTime.of(13,0) -> "MID_SESSION"
                        else -> "AFTER_1300"
                    }
                    Triple(row, maxGain, group)
                }
            }
            fun breakdown(rows: List<Triple<FixedSampledRecommendation, Double, String>>): Map<String, Any?> {
                val n = rows.size
                fun count(threshold: (Triple<FixedSampledRecommendation, Double, String>) -> Boolean): Int =
                    rows.count(threshold)
                val half = count { it.second + 1e-9 >= 0.5 }
                val arm = count { it.second + 1e-9 >= 0.55 }
                val one = count { it.second + 1e-9 >= 1.0 }
                val full = count { it.second + 1e-9 >= it.first.fullTargetPct }
                fun pct(hits: Int): Double? = if (n == 0) null else hits * 100.0 / n
                return mapOf(
                    "sampled_events" to n,
                    "at_least_0_50_pct" to half,
                    "at_least_0_55_pct" to arm,
                    "at_least_1_00_pct" to one,
                    "full_target_hits" to full,
                    "at_least_0_50_rate_pct" to pct(half),
                    "at_least_0_55_rate_pct" to pct(arm),
                    "at_least_1_00_rate_pct" to pct(one),
                    "full_target_rate_pct" to pct(full)
                )
            }
            val firstTouchObservations = matured.mapNotNull { row ->
                if (!row.entryPrice.isFinite() || row.entryPrice <= 0.0) return@mapNotNull null
                val samples = pricesByEvent[row.id].orEmpty().asSequence()
                    .filter {
                        after(row,it.atMs) &&
                            it.atMs <= anchor(row) + horizonMs &&
                            it.price.isFinite() && it.price > 0.0
                    }.sortedBy { it.atMs }.toList()
                if (samples.isEmpty() || (publicationAnchored &&
                    samples.none{it.atMs>=anchor(row)+horizonMs-180_000L})) return@mapNotNull null
                val firstHalf = samples.firstOrNull { (it.price / row.entryPrice - 1.0) * 100.0 >= 0.5 }
                val firstFull = samples.firstOrNull {
                    (it.price / row.entryPrice - 1.0) * 100.0 >= row.fullTargetPct
                }
                val firstStop = samples.firstOrNull { it.price<=row.entryPrice*.98 }
                val firstTouch=when{
                    firstStop==null&&firstFull==null->"UNRESOLVED"
                    firstStop==null->"TARGET_OBSERVED_FIRST"
                    firstFull==null->"STOP_OBSERVED_FIRST"
                    firstFull.atMs<firstStop.atMs->"TARGET_OBSERVED_FIRST"
                    firstStop.atMs<firstFull.atMs->"STOP_OBSERVED_FIRST"
                    else->"AMBIGUOUS"
                }
                val reversedAfterHalf = firstHalf?.let { hit ->
                    samples.any { it.atMs > hit.atMs && it.price < row.entryPrice }
                } ?: false
                mapOf(
                    "id" to row.id,
                    "symbol" to row.symbol,
                    "first_observed_0_50_at_ms" to firstHalf?.atMs,
                    "first_observed_full_target_at_ms" to firstFull?.atMs,
                    "first_observed_stop_at_ms" to firstStop?.atMs,
                    "sampled_first_touch" to firstTouch,
                    "sampled_mfe_pct" to samples.maxOf{(it.price/row.entryPrice-1)*100},
                    "sampled_mae_pct" to samples.minOf{(it.price/row.entryPrice-1)*100},
                    (if(publicationAnchored)"first_0_50_delay_from_publication_ms" else "first_0_50_delay_from_scan_start_ms") to firstHalf?.let {
                        it.atMs - anchor(row)
                    },
                    (if(publicationAnchored)"first_full_delay_from_publication_ms" else "first_full_delay_from_scan_start_ms") to firstFull?.let {
                        it.atMs - anchor(row)
                    },
                    "sampled_below_entry_after_0_50" to reversedAfterHalf,
                    "has_post_half_reversal_observation" to (firstHalf != null &&
                        samples.any { it.atMs > firstHalf.atMs }),
                    "not_intrabar_or_realized_profit" to true
                )
            }
            mapOf(
                "horizon_minutes" to minutes,
                "first_touch_and_reversal_examples" to firstTouchObservations.take(200),
                "matured_events" to matured.size,
                "matured_with_no_valid_sample" to (matured.size - observed.size),
                "matched_horizon_observations" to observed.size,
                "maturity_requires_sample_in_last_3m" to publicationAnchored,
                "immature_events_excluded" to (eligible.size - matured.size),
                "all" to breakdown(observed),
                "time_of_day" to observed.groupBy { it.third }
                    .mapValues { (_, rows) -> breakdown(rows) }
            )
        }
        return mapOf(
            "schema" to (if(publicationAnchored)"fixed_publication_sampled_maturity_v9083" else "fixed_sampled_maturity_v8322"),
            "source" to "COMPLETED_FULL_MARKET_LTP_SWEEPS_ONLY",
            "realized_trade_profit" to false,
            "intrabar_highs_available" to false,
            "entry_timestamp_is_scan_start_not_broker_fill" to !publicationAnchored,
            "entry_timestamp_is_actual_publication_not_broker_fill" to publicationAnchored,
            "conservative_first_postscan_sample_delay_ms" to (if(publicationAnchored)null else CONSERVATIVE_POST_SCAN_DELAY_MS),
            "unknown_publication_events_excluded" to recommendations.size-eligible.size,
            "clock_ist" to "Asia/Kolkata",
            "last_complete_sweep_at_ms" to lastCompleteSweepAtMs,
            "candidate_event_count" to recommendations.size,
            "horizons" to windows
        )
    }
}
