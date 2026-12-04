package com.amyrmo.ddl.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.amyrmo.ddl.DdlApplication
import com.amyrmo.ddl.MainActivity
import com.amyrmo.ddl.R
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.util.formatEta
import com.amyrmo.ddl.util.formatPercent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps downloads alive when the app is in the
 * background and shows one quiet notification with the overall progress.
 * The service does no downloading itself: DownloadManager owns the work,
 * this service only mirrors its state into a notification.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val app = application as DdlApplication
        scope.launch {
            var seenRunning = false
            app.downloadManager.activeDownloads.collectLatest { downloads ->
                val running = downloads.filter { it.status == DownloadStatus.RUNNING }
                if (running.isEmpty()) {
                    // Only stop after we have actually shown a running
                    // download: the first emission may arrive before the
                    // manager adds the item.
                    if (seenRunning) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } else {
                    seenRunning = true
                    val notification = buildNotification(running.size, running)
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(
        runningCount: Int,
        running: List<com.amyrmo.ddl.model.ActiveDownload>
    ): Notification {
        val first = running.first()
        val overall = running.map { it.progress }.average().toFloat()
        val title = if (runningCount == 1) {
            first.title
        } else {
            getString(R.string.notif_downloading_count, runningCount)
        }
        val eta = first.etaSeconds.takeIf { it >= 0 }?.let { formatEta(it) }
        val text = buildString {
            append(formatPercent(overall))
            if (first.speedText != null) append(" · ${first.speedText}")
            if (eta != null) append(" · $eta")
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, (overall * 100).toInt(), false)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "ddl_downloads"
        const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
