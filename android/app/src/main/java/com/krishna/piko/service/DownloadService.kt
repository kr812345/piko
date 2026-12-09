package com.krishna.piko.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.krishna.piko.R
import com.krishna.piko.catalog.ModelCatalog
import com.krishna.piko.download.ModelStore
import com.krishna.piko.ui.MainActivity
import com.krishna.piko.ui.NetworkGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var generation = 0
    private var activeId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelActive(userRequested = true)
                return START_NOT_STICKY
            }
        }
        val modelId = intent?.getStringExtra(EXTRA_ID)
        startInForeground(activePercent(modelId), getString(R.string.download_notification))
        if (modelId.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive == true) {
            if (activeId != modelId) {
                publish(
                    generation = generation,
                    modelId = modelId,
                    percent = 0,
                    label = "A download is already running",
                    running = false,
                    error = "Finish the current download first.",
                )
            }
            return START_REDELIVER_INTENT
        }
        generation += 1
        val ticket = generation
        activeId = modelId
        job = scope.launch {
            holdAwake()
            try {
                if (!NetworkGuard.hasInternet(this@DownloadService)) {
                    error(getString(R.string.gate_no_network))
                }
                val spec = ModelCatalog.byId(modelId) ?: error("That model is not in the catalog")
                val store = ModelStore(File(filesDir, "models"))
                if (!store.hasSpaceFor(spec)) {
                    error(getString(R.string.gate_no_space))
                }
                store.download(spec) { written, total ->
                    val pct = if (total <= 0L) 0 else ((written * 100) / total).toInt().coerceIn(0, 100)
                    val label = "${spec.displayName} · $pct%"
                    publish(ticket, modelId, pct, label, running = true)
                    startInForeground(pct, label)
                }
                publish(ticket, modelId, 100, "${spec.displayName} is ready.", running = false)
            } catch (error: CancellationException) {
                publish(
                    ticket,
                    modelId,
                    activePercent(modelId),
                    "Download cancelled",
                    running = false,
                    error = "Download cancelled",
                    cancelled = true,
                )
                throw error
            } catch (error: Exception) {
                publish(
                    ticket,
                    modelId,
                    activePercent(modelId),
                    error.message ?: "Download failed",
                    running = false,
                    error = calmError(error.message),
                )
            } finally {
                activeId = null
                releaseAwake()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        releaseAwake()
        super.onDestroy()
    }

    private fun cancelActive(userRequested: Boolean) {
        val id = activeId
        val ticket = generation
        job?.cancel()
        job = null
        if (userRequested && id != null) {
            publish(
                ticket,
                id,
                activePercent(id),
                "Download cancelled",
                running = false,
                error = "Download cancelled",
                cancelled = true,
            )
        }
        releaseAwake()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun publish(
        generation: Int,
        modelId: String,
        percent: Int,
        label: String,
        running: Boolean,
        error: String? = null,
        cancelled: Boolean = false,
    ) {
        DownloadBus.publish(
            DownloadBus.State(
                generation = generation,
                modelId = modelId,
                percent = percent,
                label = label,
                running = running,
                error = error,
                cancelled = cancelled,
            ),
        )
    }

    private fun activePercent(modelId: String?): Int {
        val current = DownloadBus.state
        return if (current != null && current.modelId == modelId && current.running) current.percent else 0
    }

    private fun calmError(raw: String?): String {
        val message = raw?.trim().orEmpty()
        if (message.isBlank()) return getString(R.string.err_generic)
        if (message.length > 160) return message.take(157) + "…"
        return message
    }

    private fun holdAwake() {
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "piko:download").apply {
            setReferenceCounted(false)
            acquire(MAX_HOLD_MS)
        }
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wifi.createWifiLock(mode, "piko:download").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseAwake() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }

    private fun startInForeground(percent: Int, text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancel = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .addAction(0, getString(R.string.download_cancel), cancel)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val EXTRA_ID = "model_id"
        const val ACTION_CANCEL = "com.krishna.piko.DOWNLOAD_CANCEL"
        private const val CHANNEL_ID = "piko-download"
        private const val NOTIFICATION_ID = 8
        private const val MAX_HOLD_MS = 3L * 60L * 60L * 1000L

        fun start(context: Context, modelId: String) {
            val intent = Intent(context, DownloadService::class.java).putExtra(EXTRA_ID, modelId)
            context.startForegroundService(intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL)
            context.startService(intent)
        }
    }
}
