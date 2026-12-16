package com.multify.traderpro

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import com.multify.traderpro.service.TradingEngineService
import com.multify.traderpro.ui.screens.FixedLiteApp
import com.multify.traderpro.ui.theme.MultifyTraderTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var auditLogger: com.multify.traderpro.data.logging.AuditLogger
    private var frameThread: android.os.HandlerThread? = null
    private var frameListener: android.view.Window.OnFrameMetricsAvailableListener? = null
    private fun startFrameEvidence() {
        val thread=android.os.HandlerThread("phayra-frame-evidence",android.os.Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        frameThread=thread
        var started=android.os.SystemClock.elapsedRealtime()
        var frames=0L
        var slow=0L
        var dropped=0L
        var maxNs=0L
        val listener=android.view.Window.OnFrameMetricsAvailableListener { _, metrics, droppedReports ->
            val total=metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
            if(total>=0){
                frames++
                if(total>32_000_000L)slow++
                maxNs=maxOf(maxNs,total)
            }
            dropped+=droppedReports.toLong()
            val now=android.os.SystemClock.elapsedRealtime()
            if(now-started>=60_000L){
                auditLogger.logAsync("ANDROID_PERFORMANCE","FRAME_WINDOW_V10009",mapOf(
                    "frames" to frames,"over_32ms" to slow,"max_frame_ms" to maxNs/1_000_000.0,
                    "dropped_metric_reports" to dropped,"window_ms" to now-started,
                    "foreground_window_only" to true))
                started=now;frames=0;slow=0;dropped=0;maxNs=0
            }
        }
        frameListener=listener
        window.addOnFrameMetricsAvailableListener(listener,android.os.Handler(thread.looper))
    }
    override fun onDestroy() {
        frameListener?.let { window.removeOnFrameMetricsAvailableListener(it) }
        frameListener=null
        frameThread?.quitSafely()
        frameThread=null
        super.onDestroy()
    }

    private val notificationsPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        startFrameEvidence()
        requestPostNotificationsIfNeeded()
        TradingEngineService.start(this)
        setContent {
            MultifyTraderTheme(darkTheme = isSystemInDarkTheme()) {
                FixedLiteApp()
            }
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
