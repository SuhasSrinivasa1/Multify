package com.multify.traderpro.data.repository

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.multify.traderpro.MainActivity
import com.multify.traderpro.R
import com.multify.traderpro.data.logging.AuditLogger
import com.multify.traderpro.engine.LiveNewsSentimentPolicy
import com.multify.traderpro.engine.NseEquitySessionCalendar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.withLock

/** Notification-only exchange news capture; no Groww calls or order client. */
@Singleton
class LiveNewsIntelligence @Inject constructor(
    @ApplicationContext private val context:Context,private val monitor:ForecastNewsMonitor,
    private val journal:ForecastNewsJournal,private val sweepStore:FixedMarketDiscoveryStateStore,
    private val audit:AuditLogger
) {
    data class Pattern(val key:String,val samples:Int,val days:Int,val correct:Int)
    data class Snapshot(val events:List<ForecastNewsEvent>,val patterns:List<Pattern>,val lastPollMs:Long,val sourceStatus:String)
    private val india=ZoneId.of("Asia/Kolkata")
    @Volatile private var lastPollMs=0L
    private var lastSweepMs=0L
    private var lastPermissionAuditAtMs=0L
    private val prefs=context.getSharedPreferences("live_news_intelligence_v1",Context.MODE_PRIVATE)
    private val cycleMutex=kotlinx.coroutines.sync.Mutex()
    suspend fun cycle() = cycleMutex.withLock {
        fun processAvailable(){
            val now=ZonedDateTime.now(india)
            if(NseEquitySessionCalendar.isOpen(now)){
                observeSweep(now)
                observeDirectBatches(now)
                alertFresh(now)
            }
        }
        processAvailable()
        val startedAt=System.currentTimeMillis()
        val added=monitor.poll { processAvailable() }
        lastPollMs=System.currentTimeMillis()
        processAvailable()
        val today=ZonedDateTime.now(india).toLocalDate()
        val recent=journal.recent(3000).filter {
            Instant.ofEpochMilli(it.publishedAtMs).atZone(india).toLocalDate()==today
        }
        val manager=context.getSystemService(NotificationManager::class.java)
        audit.logAsync("LIVE_NEWS","CYCLE_DELIVERY_PROFILE_V9081",mapOf(
            "poll_duration_ms" to (lastPollMs-startedAt),"new_events" to added,
            "feed_status" to monitor.liveFeedStatus(),"today_rows_in_recent_3000" to recent.size,
            "positive" to recent.count{it.liveNews?.sentiment=="POSITIVE"},
            "negative" to recent.count{it.liveNews?.sentiment=="NEGATIVE"},
            "unresolved_symbol" to recent.count{it.symbol.isBlank()},
            "bse_code_only" to recent.count{it.symbol.startsWith("BSE:")},
            "direct_baseline" to recent.count{it.liveNews?.directBaseline!=null},
            "direct_60m_matured" to recent.count{it.liveNews?.directOutcome60Pct!=null},
            "already_posted" to recent.count{it.liveNews?.alertedAtMs!=null},
            "directional_unposted_publication_too_old" to recent.count{
                it.liveNews?.sentiment in setOf("POSITIVE","NEGATIVE")&&it.liveNews?.alertedAtMs==null&&lastPollMs-it.publishedAtMs>15*60_000L},
            "directional_unposted_observation_too_old" to recent.count{
                it.liveNews?.sentiment in setOf("POSITIVE","NEGATIVE")&&it.liveNews?.alertedAtMs==null&&lastPollMs-it.firstSeenAtMs>5*60_000L},
            "notifications_enabled" to manager.areNotificationsEnabled(),
            "channel_importance" to manager.getNotificationChannel("live_stock_news_v1")?.importance,
            "market_open" to NseEquitySessionCalendar.isOpen(ZonedDateTime.now(india)),
            "no_orders" to true,"groww_requests" to 0))
    }
    fun snapshot():Snapshot {
        val cutoff=ZonedDateTime.now(india).toLocalDate().atStartOfDay(india).toInstant().toEpochMilli()
        val rows=journal.recent(10000).filter{it.liveNews!=null}
        fun day(row:ForecastNewsEvent)=Instant.ofEpochMilli(row.publishedAtMs).atZone(india).toLocalDate().toString()
        val groups=rows.filter{it.publishedAtMs<cutoff && it.liveNews?.outcome60Pct!=null && (it.liveNews?.outcome60AtMs?:Long.MAX_VALUE)<cutoff}
            .distinctBy{listOf(it.symbol,day(it),it.category,it.liveNews?.sentiment).joinToString("|")}
            .groupBy{it.category+" · "+it.liveNews?.sentiment}
        val patterns=groups.mapNotNull{(key,items)->
            val samples=items.mapNotNull{r->LiveNewsSentimentPolicy.directionalReturn(r.liveNews?.sentiment.orEmpty(),r.liveNews?.outcome60Pct?:return@mapNotNull null)}
            if(samples.isEmpty())null else Pattern(key,samples.size,items.map{day(it)}.distinct().size,samples.count{it>0})
        }.sortedByDescending{it.samples}
        return Snapshot(rows.sortedByDescending{it.publishedAtMs}.take(100),patterns,lastPollMs,monitor.liveFeedStatus())
    }
    // No extra network calls. A sweep-completion clock alone cannot prove the
    // quote request was made after the filing became known.
    private fun observeDirectBatches(now:ZonedDateTime) {
        val end=System.currentTimeMillis()
        val rows=journal.recent(3000).filter{r->
            r.symbol.isNotBlank()&&!r.symbol.startsWith("BSE:")&&r.liveNews?.sentiment in setOf("POSITIVE","NEGATIVE")&&
            r.dailyTopFiveKnownAtMs!=null&&end-maxOf(r.firstSeenAtMs,r.publishedAtMs,r.dailyTopFiveKnownAtMs?:0L) in 0L..75*60_000L
        }
        val samples=com.multify.traderpro.data.network.ResearchLtpBatchJournal.samplesFor(
            rows.map{it.symbol}.toSet(),end-10*60_000L,end)
        for(row in rows){
            val m=row.liveNews?:continue
            val known=maxOf(row.firstSeenAtMs,row.publishedAtMs,row.dailyTopFiveKnownAtMs?:continue)
            val eligible=samples[row.symbol].orEmpty().filter{it.started>=known&&
                Instant.ofEpochMilli(it.receipt).atZone(india).toLocalDate()==now.toLocalDate()}.sortedBy{it.receipt}
            // A materially changed issuer or sentiment gets a new knowledge anchor.
            var next=if(m.directKnowledgeAtMs==known)m else m.copy(directKnowledgeAtMs=known,
                directBaseline=null,directBaselineAtMs=null,directOutcome5Pct=null,directOutcome15Pct=null,
                directOutcome30Pct=null,directOutcome60Pct=null,directOutcome60AtMs=null)
            for(s in eligible){
                if(next.directBaseline==null){
                    if(s.receipt-known in 0L..5*60_000L)next=next.copy(directBaseline=s.price,directBaselineAtMs=s.receipt)
                    continue
                }
                val anchor=next.directBaselineAtMs?:continue
                if(s.started<=anchor)continue
                val elapsed=s.receipt-anchor
                val change=(s.price/(next.directBaseline?:continue)-1)*100
                fun within(minutes:Int)=elapsed in minutes*60_000L..(minutes+5)*60_000L
                next=next.copy(directOutcome5Pct=next.directOutcome5Pct?:change.takeIf{within(5)},
                    directOutcome15Pct=next.directOutcome15Pct?:change.takeIf{within(15)},
                    directOutcome30Pct=next.directOutcome30Pct?:change.takeIf{within(30)},
                    directOutcome60Pct=next.directOutcome60Pct?:change.takeIf{within(60)},
                    directOutcome60AtMs=next.directOutcome60AtMs?:s.receipt.takeIf{within(60)})
            }
            if(next!=m)journal.update(row.copy(liveNews=next))
        }
    }
    private fun observeSweep(now:ZonedDateTime) {
        val day=now.toLocalDate().toString()
        val health=sweepStore.loadHealth(day)?:return
        if(health.abortedForNetwork||health.batchErrors!=0||health.coverageRatio<.85)return
        val sweep=sweepStore.load(day)?:return
        val at=sweep.updatedAtMs
        if(at<=lastSweepMs||System.currentTimeMillis()-at !in 0L..180_000L)return
        lastSweepMs=at
        for(row in journal.recent(3000)) {
            val m=row.liveNews?:continue
            if(row.symbol.isBlank()||row.symbol.startsWith("BSE:")||at<row.firstSeenAtMs||
                at-row.firstSeenAtMs>100*60_000L||m.outcome60Pct!=null)continue
            val p=sweep.previousLtps[row.symbol]?.takeIf{it.isFinite()&&it>0}?:continue
            if(m.baseline==null) {
                if(at-row.firstSeenAtMs<=5*60_000L)
                    journal.update(row.copy(liveNews=m.copy(baseline=p,baselineAtMs=at)))
                continue
            }
            val base=m.baseline.takeIf{it.isFinite()&&it>0}?:continue
            val elapsed=at-(m.baselineAtMs?:continue)
            if(elapsed<=0)continue
            val change=(p/base-1)*100
            val next=m.copy(
                outcome15Pct=m.outcome15Pct?:change.takeIf{elapsed in 15*60_000L..20*60_000L},
                outcome30Pct=m.outcome30Pct?:change.takeIf{elapsed in 30*60_000L..35*60_000L},
                outcome60Pct=m.outcome60Pct?:change.takeIf{elapsed in 60*60_000L..65*60_000L},
                outcome60AtMs=m.outcome60AtMs?:at.takeIf{elapsed in 60*60_000L..65*60_000L})
            if(next!=m)journal.update(row.copy(liveNews=next))
        }
    }
    private fun alertFresh(now:ZonedDateTime) {
        val at=System.currentTimeMillis()
        val manager=context.getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled()){
            if(at-lastPermissionAuditAtMs>=15*60_000L){
                lastPermissionAuditAtMs=at
                audit.logAsync("LIVE_NEWS","NOTIFICATIONS_DISABLED_V9061",mapOf("no_orders" to true))
            }
            return
        }
        manager.createNotificationChannel(NotificationChannel("live_stock_news_v1","Stock news · sentiment alerts",NotificationManager.IMPORTANCE_HIGH))
        if(manager.getNotificationChannel("live_stock_news_v1")?.importance==NotificationManager.IMPORTANCE_NONE){
            if(at-lastPermissionAuditAtMs>=15*60_000L){
                lastPermissionAuditAtMs=at
                audit.logAsync("LIVE_NEWS","CHANNEL_DISABLED_V9061",mapOf("no_orders" to true))
            }
            return
        }
        val intent=PendingIntent.getActivity(context,9058,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        for(row in journal.recent(1000).filter{r->
            val m=r.liveNews
            m!=null&&m.sentiment in setOf("POSITIVE","NEGATIVE")&&r.symbol.isNotBlank()&&m.alertedAtMs==null&&
                at-r.publishedAtMs in 0L..15*60_000L&&at-r.firstSeenAtMs in 0L..5*60_000L&&
                Instant.ofEpochMilli(r.publishedAtMs).atZone(india).toLocalDate()==now.toLocalDate()
        }.sortedBy{it.publishedAtMs}) {
            val m=row.liveNews?:continue
            val symbol=row.symbol
            val key=symbol+"|"+m.sentiment+"|"+row.category
            val quiet=at-prefs.getLong(key,0L) in 0L..5*60_000L
            val name=if(symbol.startsWith("BSE:"))row.headline.substringBefore(" - ").take(60)+" · "+symbol else symbol
            val details=row.headline+"\n"+m.evidence+"\nCatalysts 1h / 3h / 5h: "+m.cluster1h+" / "+m.cluster3h+" / "+m.cluster5h+"\n"+row.source+" · sentiment estimate, not a trade instruction"
            val n=NotificationCompat.Builder(context,"live_stock_news_v1")
                .setSmallIcon(R.drawable.ic_stat_trader).setColor(if(m.sentiment=="POSITIVE")0xff15803d.toInt() else 0xffb91c1c.toInt())
                .setContentTitle(name+" · "+m.sentiment).setContentText(row.headline.take(160))
                .setStyle(NotificationCompat.BigTextStyle().bigText(details)).setSubText("Phayra News Intelligence")
                .setContentIntent(intent).setAutoCancel(true).setOnlyAlertOnce(quiet).setSilent(quiet).setPriority(NotificationCompat.PRIORITY_HIGH).build()
            manager.notify("phayra_news_"+symbol,9058,n)
            prefs.edit().putLong(key,at).apply()
            journal.update(row.copy(liveNews=m.copy(alertedAtMs=at)))
            audit.logAsync("LIVE_NEWS","SENTIMENT_NOTIFICATION",mapOf("symbol" to symbol,"direction" to m.sentiment,"source" to row.source,"published_at_ms" to row.publishedAtMs,
                "first_seen_at_ms" to row.firstSeenAtMs,"posted_at_ms" to at,"silent_duplicate" to quiet,
                "notification_post_requested_not_device_delivery" to true,"no_orders" to true,"groww_requests" to 0))
        }
    }
}
