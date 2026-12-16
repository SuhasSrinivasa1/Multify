package com.multify.traderpro.data.repository

import android.content.Context
import com.google.gson.GsonBuilder
import com.multify.traderpro.engine.FixedImmediateDisplayPolicy as Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.multify.traderpro.data.local.LongForecastEntity
import com.multify.traderpro.data.network.ForecastDto
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

internal data class FixedRecommendationRecord(
    val id: Long,
    val recommendationDate: String,
    val rank: Int,
    val symbol: String,
    val entryPrice: Double,
    val targetPct: Double,
    val targetPrice: Double,
    val confidence: Double,
    val score: Double,
    val strategy: String,
    val regime: String,
    val marketRegime: String,
    val championKey: String,
    val reason: String,
    val generatedAtMs: Long,
    val status: String = "ACTIVE",
    val targetHitAtMs: Long? = null,
    val lastPrice: Double,
    val maxFavourablePct: Double = 0.0,
    val maxAdversePct: Double = 0.0,
    val lastObservedAtMs: Long,
    val qualityTier: String = "PRIMARY",
    val executionEligible: Boolean = true
) {
    fun toDto(): ForecastDto = ForecastDto(
        rank = rank,
        symbol = symbol,
        confidence = confidence,
        score = score,
        reason = reason,
        entryPrice = entryPrice,
        targetPrice = targetPrice,
        targetPct = targetPct,
        status = status,
        strategy = strategy,
        regime = regime,
        marketRegime = marketRegime,
        championTag = championKey,
        maxFavourablePct = maxFavourablePct,
        maxAdversePct = maxAdversePct,
        generatedAtMs = generatedAtMs,
        qualityTier = qualityTier,
        executionEligible = executionEligible
    )
}

internal data class FixedScanObservation(
    val recommendationDate: String,
    val scanAtMs: Long,
    val symbol: String,
    val qualityTier: String,
    val publishEligible: Boolean,
    val executionEligible: Boolean,
    val observedPrice: Double? = null
)

private data class FixedRecommendationState(
    val recommendations: List<FixedRecommendationRecord> = emptyList(),
    val observations: List<FixedScanObservation> = emptyList()
)

@Singleton
class FixedRecommendationStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("fixed_recommendations_v75", Context.MODE_PRIVATE)
    private val gson = GsonBuilder().disableHtmlEscaping().create()
    private val displayState = MutableStateFlow<List<Display.Row>>(emptyList())
    internal val immediateDisplay = displayState.asStateFlow()

    @Synchronized
    internal fun archivedRecommendations(): List<FixedRecommendationRecord> = load().recommendations

    /** Read-only archive of the existing last five dates of full Fixed tier observations. */
    @Synchronized
    internal fun archivedObservations(): List<FixedScanObservation> = load().observations

    @Synchronized
    internal fun recommendations(date: String): List<FixedRecommendationRecord> =
        load().recommendations.filter { it.recommendationDate == date }.sortedBy { it.rank }

    @Synchronized
    internal fun observations(date: String): List<FixedScanObservation> =
        load().observations.filter { it.recommendationDate == date }.sortedBy { it.scanAtMs }

    @Synchronized
    internal fun seedFromAdaptiveIfEmpty(date: String, rows: List<LongForecastEntity>) {
        if (recommendations(date).isNotEmpty() || rows.isEmpty()) return
        val state = load()
        val seeded = rows.map { row ->
            FixedRecommendationRecord(
                id = fixedId(date, row.symbol),
                recommendationDate = date,
                rank = row.rank,
                symbol = row.symbol,
                entryPrice = row.entryPrice,
                targetPct = row.targetPct,
                targetPrice = row.targetPrice,
                confidence = row.confidence,
                score = row.score,
                strategy = row.strategy,
                regime = row.regime,
                marketRegime = row.marketRegime,
                championKey = row.championKey,
                reason = "Frozen v7.4.1 seed · ${row.reason}",
                generatedAtMs = row.generatedAtMs,
                status = row.status,
                targetHitAtMs = row.targetHitAtMs,
                lastPrice = row.lastPrice,
                maxFavourablePct = row.maxFavourablePct,
                maxAdversePct = row.maxAdversePct,
                lastObservedAtMs = row.lastObservedAtMs,
                qualityTier = row.qualityTier,
                executionEligible = row.executionEligible
            )
        }
        save(state.copy(recommendations = retainDays(state.recommendations + seeded)))
    }

    @Synchronized
    internal fun upsert(record: FixedRecommendationRecord) {
        val state = load()
        // Separate, immutable event identity. Multiple genuinely independent
        // setups can share a symbol/date; an outcome update must touch only its
        // original event, never delete a newer recommendation.
        val rows = state.recommendations
            .filterNot { it.id == record.id }
            .toMutableList()
        rows += record
        save(state.copy(recommendations = retainDays(rows)))
        // Only a genuinely new, persisted official record may replace the watch row.
        if(state.recommendations.none{it.id==record.id} && record.status=="ACTIVE" &&
            Display.eligible(record.qualityTier,true,record.executionEligible,record.entryPrice)) {
            val at=System.currentTimeMillis()
            val current=displayState.value.filter{it.day==record.recommendationDate && it.scanAtMs==record.generatedAtMs}
            displayState.value=current.filterNot{it.symbol.equals(record.symbol,true)}+
                Display.Row(record.recommendationDate,record.symbol,record.generatedAtMs,record.entryPrice,at,true)
        }
    }

    @Synchronized
    internal fun appendObservations(rows: List<FixedScanObservation>) {
        if (rows.isEmpty()) return
        val state = load()
        val merged = (state.observations + rows)
            .distinctBy { "${it.recommendationDate}|${it.scanAtMs}|${it.symbol.uppercase(Locale.US)}" }
        save(state.copy(observations = retainObservationDays(merged)))
        // A completed ranked observation is visible immediately, not a trade signal.
        val newest=rows.maxOf{it.scanAtMs}
        val at=System.currentTimeMillis()
        displayState.value=rows.filter{it.scanAtMs==newest&&Display.eligible(it.qualityTier,it.publishEligible,it.executionEligible,it.observedPrice)}
            .filterNot{row->state.recommendations.any{it.recommendationDate==row.recommendationDate&&it.symbol.equals(row.symbol,true)}}
            .map{Display.Row(it.recommendationDate,it.symbol,it.scanAtMs,requireNotNull(it.observedPrice),at)}
    }

    @Synchronized
    internal fun update(record: FixedRecommendationRecord) = upsert(record)

    @Synchronized
    internal fun updateObservedBatch(updates: List<FixedRecommendationRecord>) {
        if (updates.isEmpty()) return
        val state = load()
        val byId = updates.associateBy { it.id }
        val merged = state.recommendations.map { current ->
            val next = byId[current.id]
            if (next == null || next.lastObservedAtMs <= current.lastObservedAtMs) current
            else current.copy(
                status = if (next.status == "TARGET_HIT") "TARGET_HIT" else current.status,
                targetHitAtMs = current.targetHitAtMs ?: next.targetHitAtMs,
                lastPrice = next.lastPrice,
                maxFavourablePct = maxOf(current.maxFavourablePct, next.maxFavourablePct),
                maxAdversePct = maxOf(current.maxAdversePct, next.maxAdversePct),
                lastObservedAtMs = next.lastObservedAtMs
            )
        }
        save(state.copy(recommendations = merged))
    }
    private var cachedState: FixedRecommendationState? = null
    private fun load(): FixedRecommendationState {
        cachedState?.let { return it }
        val raw = prefs.getString(KEY_STATE, null) ?: return FixedRecommendationState()
        return (runCatching { gson.fromJson(raw, FixedRecommendationState::class.java) }
            .getOrNull() ?: FixedRecommendationState()).also { cachedState = it }
    }

    private fun save(state: FixedRecommendationState) {
        if (state == cachedState) return
        check(prefs.edit().putString(KEY_STATE, gson.toJson(state)).commit()) { "Fixed persistence failed" }
        cachedState = state
    }

    private fun retainDays(rows: List<FixedRecommendationRecord>): List<FixedRecommendationRecord> {
        val dates = rows.map { it.recommendationDate }.distinct().sortedDescending().take(30).toSet()
        return rows.filter { it.recommendationDate in dates }
    }

    private fun retainObservationDays(rows: List<FixedScanObservation>): List<FixedScanObservation> {
        val dates = rows.map { it.recommendationDate }.distinct().sortedDescending().take(5).toSet()
        return rows.filter { it.recommendationDate in dates }
    }

    companion object {
        private const val KEY_STATE = "state"
        internal fun fixedId(date: String, symbol: String): Long {
            val x = "$date|${symbol.uppercase(Locale.US)}|FIXED-V741".hashCode().toLong()
            return if (x == Long.MIN_VALUE) 1L else kotlin.math.abs(x).coerceAtLeast(1L)
        }

        /** Event identity includes the unique scan-start, not only date+symbol. */
        internal fun fixedEventId(date: String, symbol: String, scanAtMs: Long): Long {
            // Use a stable 63-bit ID. A 32-bit String.hashCode() is too small
            // for an append-only multi-event archive spanning many sessions.
            val text = "$date|${symbol.uppercase(Locale.US)}|$scanAtMs|FIXED-V806"
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray(Charsets.UTF_8))
            var result = 0L
            for (i in 0 until 8) {
                result = (result shl 8) or (digest[i].toLong() and 0xffL)
            }
            return (result and Long.MAX_VALUE).coerceAtLeast(1L)
        }
    }
}
