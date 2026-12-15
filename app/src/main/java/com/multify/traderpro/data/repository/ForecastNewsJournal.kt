package com.multify.traderpro.data.repository

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.time.Instant
import java.time.ZoneId
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Append-only, portable forecast-only event journal. No API keys, holdings or order state. */
data class LiveNewsMeta(
    val sentiment:String,val evidence:String,val reportedPercentages:List<Double>,
    val cluster1h:Int,val cluster3h:Int,val cluster5h:Int,
    val alertedAtMs:Long?=null,val baseline:Double?=null,val baselineAtMs:Long?=null,
    val outcome15Pct:Double?=null,val outcome30Pct:Double?=null,val outcome60Pct:Double?=null,
    val outcome60AtMs:Long?=null,
    val directBaseline:Double?=null,val directBaselineAtMs:Long?=null,
    val directKnowledgeAtMs:Long?=null,val directOutcome5Pct:Double?=null,
    val directOutcome15Pct:Double?=null,val directOutcome30Pct:Double?=null,
    val directOutcome60Pct:Double?=null,val directOutcome60AtMs:Long?=null
)
data class ForecastNewsEvent(
    val id: String,
    val source: String,
    val symbol: String,
    val headline: String,
    val summary: String,
    val url: String,
    val category: String,
    val direction: String,
    val publishedAtMs: Long,
    val firstSeenAtMs: Long,
    val featureJson: String,
    val classificationConfidence: Double,
    val status: String = "NEW",
    val rationale: String = "",
    val baselinePrice: Double? = null,
    val baselineAtMs: Long? = null,
    val maxFavourablePct: Double = 0.0,
    val maxAdversePct: Double = 0.0,
    val lastObservedPrice: Double? = null,
    val lastObservedAtMs: Long? = null,
    val firstOnePctAtMs: Long? = null,
    val completedAtMs: Long? = null,
    val liveNews: LiveNewsMeta? = null,
    val dailyTopFiveKnownAtMs: Long? = null
)

@Singleton
class ForecastNewsJournal @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.filesDir, "forecast_news_events.jsonl")
    private val gson = GsonBuilder().serializeNulls().create()
    private val lock = Any()
    private val latest = LinkedHashMap<String, ForecastNewsEvent>()

    init {
        if (file.isFile) file.forEachLine { line ->
            runCatching { gson.fromJson(line, ForecastNewsEvent::class.java) }
                .getOrNull()?.let { if (it.id.isNotBlank()) latest[it.id] = it }
        }
    }

    /** A write is durable before this method reports a new event. */
    fun addIfAbsent(row: ForecastNewsEvent): Boolean = synchronized(lock) {
        if (row.id in latest) return@synchronized false
        val stored=row.copy(dailyTopFiveKnownAtMs=System.currentTimeMillis())
        append(stored)
        latest[row.id] = stored
        true
    }

    fun update(row: ForecastNewsEvent) = synchronized(lock) {
        val prior=requireNotNull(latest[row.id]) { "Unknown news event" }
        // Only a material change to the prediction input advances its knowledge clock.
        // Outcome and notification updates cannot refresh old evidence.
        val changed=prior.symbol!=row.symbol || prior.headline!=row.headline ||
            prior.summary!=row.summary || prior.liveNews?.sentiment!=row.liveNews?.sentiment
        val stored=row.copy(dailyTopFiveKnownAtMs=if(changed)System.currentTimeMillis() else prior.dailyTopFiveKnownAtMs)
        append(stored)
        latest[row.id] = stored
    }

    fun find(id: String): ForecastNewsEvent? = synchronized(lock) { latest[id] }

    fun recent(limit: Int = 500): List<ForecastNewsEvent> = synchronized(lock) {
        latest.values.drop((latest.size-limit).coerceAtLeast(0))
    }

    /** No news collected or newly resolved after cutoff can enter the morning model. */
    fun dailyTopFiveAsOf(startMs:Long,cutoffMs:Long):List<ForecastNewsEvent> = synchronized(lock) {
        latest.values.filter { it.publishedAtMs in startMs..cutoffMs &&
            it.firstSeenAtMs in startMs..cutoffMs &&
            (it.dailyTopFiveKnownAtMs?:Long.MAX_VALUE)<=cutoffMs }
    }

    fun dueForEvaluation(nowMs: Long, limit: Int = 3): List<ForecastNewsEvent> = synchronized(lock) {
        // Prioritize fresh intraday headlines, then replay after-hours/weekend items
        // at the next NSE open. Never discard them merely because they exceed 20 min.
        latest.values.asSequence().filter { it.status == "NEW" && it.symbol.isNotBlank() &&
            it.publishedAtMs in (nowMs - 96L * 3_600_000L)..nowMs
        }.sortedByDescending { it.publishedAtMs }.take(limit).toList()
    }

    fun dueForOutcome(nowMs: Long, limit: Int = 4): List<ForecastNewsEvent> = synchronized(lock) {
        latest.values.asSequence().filter { it.baselinePrice != null && it.completedAtMs == null &&
            (it.lastObservedAtMs == null || nowMs - it.lastObservedAtMs >= 60_000L)
        }.sortedBy { it.lastObservedAtMs ?: 0L }.take(limit).toList()
    }

    /** Purely prior completed outcomes: no future or same-day labels leak into prediction. */
    data class CategoryStats(val category: String, val observations: Int, val hitsOnePct: Int,
        val distinctDays: Int, val hitRate: Double, val averageMfe: Double)

    fun completedCategoryStats(beforeMs: Long): List<CategoryStats> = synchronized(lock) {
        latest.values.filter { row -> row.completedAtMs != null &&
            row.completedAtMs < beforeMs && row.baselinePrice != null &&
            row.category != "OTHER" && row.lastObservedAtMs != null
        }.groupBy { it.category }.map { (category, rows) ->
            val hits = rows.count { it.firstOnePctAtMs != null }
            CategoryStats(category, rows.size, hits,
                rows.map { it.publishedAtMs / (24 * 60 * 60_000L) }.distinct().size,
                hits.toDouble() / rows.size, rows.map { it.maxFavourablePct }.average())
        }.sortedByDescending { it.observations }
    }

    /** Prior-session outcome cohorts, stratified by category, company size,
     * independent catalyst count and measured financial materiality.
     * One symbol per market day / key prevents multiple notifications from inflating the denominator.
     */
    data class PatternStats(val key: String, val observations: Int, val wins: Int,
                            val distinctDays: Int, val hitRate: Double, val averageMfe: Double)

    fun completedPatternStats(beforeMs: Long): List<PatternStats> = synchronized(lock) {
        val india = ZoneId.of("Asia/Kolkata")
        latest.values.asSequence().filter { row ->
            row.completedAtMs != null && row.completedAtMs < beforeMs &&
                row.baselinePrice != null && row.lastObservedAtMs != null
        }.mapNotNull { row ->
            val key = runCatching {
                JsonParser.parseString(row.featureJson).asJsonObject
                    .get("news_pattern_key")?.asString
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val day = Instant.ofEpochMilli(row.publishedAtMs).atZone(india).toLocalDate().toString()
            Triple(row, key, day)
        }.distinctBy { (row, key, day) -> "$day|$key|${row.symbol}" }
            .groupBy { it.second }.map { (key, group) ->
                val wins = group.count { it.first.firstOnePctAtMs != null }
                PatternStats(key, group.size, wins, group.map { it.third }.distinct().size,
                    wins.toDouble() / group.size, group.map { it.first.maxFavourablePct }.average())
            }.sortedByDescending { it.observations }
    }

    /** Exports the full immutable event/update stream, not just newest rows. */
    fun archive(): String = synchronized(lock) { if (file.exists()) file.readText() else "" }

    /** Idempotent merge, keeping locally newer observations; never enables a trading state. */
    fun restore(jsonl: String): Int = synchronized(lock) {
        var restored = 0
        jsonl.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val row = runCatching { gson.fromJson(line, ForecastNewsEvent::class.java) }.getOrNull()
                ?: return@forEach
            if (row.id.isBlank() || row.id.length > 128 || row.symbol.length > 32) return@forEach
            val local = latest[row.id]
            if (local == null || maxOf(row.lastObservedAtMs ?: row.firstSeenAtMs, row.liveNews?.outcome60AtMs ?: 0L, row.liveNews?.directOutcome60AtMs ?: 0L, row.liveNews?.alertedAtMs ?: 0L) >
                maxOf(local.lastObservedAtMs ?: local.firstSeenAtMs, local.liveNews?.outcome60AtMs ?: 0L, local.liveNews?.directOutcome60AtMs ?: 0L, local.liveNews?.alertedAtMs ?: 0L)) {
                val stored=row.copy(dailyTopFiveKnownAtMs=System.currentTimeMillis())
                append(stored)
                latest[row.id] = stored
                restored++
            }
        }
        restored
    }

    private fun append(row: ForecastNewsEvent) {
        file.appendText(gson.toJson(row) + "\n")
    }
}
