package com.amyrmo.ddl.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.amyrmo.ddl.DdlApplication
import com.amyrmo.ddl.MainActivity
import com.amyrmo.ddl.R
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.util.LocaleHelper
import com.amyrmo.ddl.util.formatEta
import com.amyrmo.ddl.util.formatPercent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps downloads alive in the background and
 * mirrors the queue into one ongoing notification (with Pause all / Cancel
 * all). DownloadManager owns the work.
 *
 * Fixed from v1.0.0:
 *  - startForeground was only called once a download was RUNNING; a queued
 *    or quickly-failing download left startForegroundService() without
 *    startForeground() -> ForegroundServiceDidNotStartInTimeException crash.
 *  - startForeground(id, n, type) is API 29+, but minSdk is 26: crash
 *    (NoSuchMethodError) on Android 8/9. ServiceCompat handles both.
 *  - Android 12+ forbids starting a foreground service from the background
 *    (ForegroundServiceStartNotAllowedException); [start] now catches it.
 *  - Android 15 dataSync time limit: onTimeout stops the service cleanly.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DdlApplication
        // Always enter the foreground first, within the 5 s window.
        goForeground(buildNotification(app.downloadManager.activeDownloads.value))
        when (intent?.action) {
            ACTION_PAUSE_ALL -> app.downloadManager.pauseAll()
            ACTION_CANCEL_ALL -> app.downloadManager.cancelAll()
        }
        if (!observing) {
            observing = true
            scope.launch {
                app.downloadManager.activeDownloads.collectLatest { downloads ->
                    val busy = downloads.any {
                        it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED
                    }
                    if (!busy) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notifyProgress(buildNotification(downloads))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: dataSync services get ~6 h per day. Pause instead of crashing.
        (application as DdlApplication).downloadManager.pauseAll()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(notification: Notification) {
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed", e)
        }
    }

    private fun notifyProgress(notification: Notification) {
        if (!canNotify(this)) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun buildNotification(downloads: List<ActiveDownload>): Notification {
        val running = downloads.filter { it.status == DownloadStatus.RUNNING }
        val queued = downloads.count { it.status == DownloadStatus.QUEUED }
        val first = running.firstOrNull()
        val title = when {
            running.size == 1 -> first!!.title
            running.size > 1 -> getString(R.string.notif_downloading_count, running.size)
            else -> getString(R.string.notif_waiting)
        }
        val overall = if (running.isEmpty()) 0f else running.map { it.progress }.average().toFloat()
        val text = buildString {
            if (first != null) {
                append(formatPercent(overall))
                first.speedText?.let { append(" · ").append(it) }
                first.etaSeconds.takeIf { it >= 0 }?.let { append(" · ").append(formatEta(it)) }
            }
            if (queued > 0) {
                if (isNotEmpty()) append(" · ")
                append(getString(R.string.notif_queued_count, queued))
            }
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.pause_all), serviceAction(ACTION_PAUSE_ALL, 11))
            .addAction(0, getString(R.string.cancel_all), serviceAction(ACTION_CANCEL_ALL, 12))
        if (first == null || first.postProcessing) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (overall * 100).toInt(), false)
        }
        return builder.build()
    }

    private fun serviceAction(action: String, req: Int): PendingIntent =
        PendingIntent.getService(
            this,
            req,
            Intent(this, DownloadService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    companion object {
        private const val TAG = "DDL-Service"
        const val CHANNEL_ID = "ddl_downloads"
        const val CHANNEL_DONE_ID = "ddl_done"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PAUSE_ALL = "com.amyrmo.ddl.PAUSE_ALL"
        const val ACTION_CANCEL_ALL = "com.amyrmo.ddl.CANCEL_ALL"

        /** Starts the service; call from a user action while the app is visible. */
        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Background start not allowed (Android 12+): the downloads
                // keep running in the app process while it is alive.
                Log.w(TAG, "could not start foreground service", e)
            }
        }

        fun canNotify(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_DOWNLOADS
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_desc)
                    setShowBadge(false)
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DONE_ID,
                    context.getString(R.string.notif_done_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notif_done_channel_desc)
                }
            )
        }

        /** "Download finished" / "Download failed" notification. */
        fun notifyFinished(context: Context, id: String, title: String, success: Boolean) {
            if (!canNotify(context)) return
            val n = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(
                    context.getString(if (success) R.string.notif_done_title else R.string.notif_failed_title)
                )
                .setContentText(title)
                .setContentIntent(openAppIntent(context))
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(id.hashCode(), n)
            } catch (_: SecurityException) {
            }
        }
    }
}
