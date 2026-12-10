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
import com.amyrmo.ddl.model.TorrentPhase
import com.amyrmo.ddl.util.LocaleHelper
import com.amyrmo.ddl.util.formatEta
import com.amyrmo.ddl.util.formatPercent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
        val itemId = intent?.getStringExtra(EXTRA_ID)
        when (intent?.action) {
            ACTION_PAUSE_ALL -> app.downloadManager.pauseAll()
            ACTION_CANCEL_ALL -> app.downloadManager.cancelAll()
            ACTION_PAUSE -> itemId?.let { app.downloadManager.pause(it) }
            ACTION_CANCEL -> itemId?.let { app.downloadManager.cancel(it) }
        }
        if (!observing) {
            observing = true
            scope.launch {
                var lastPost = 0L
                var lastShape = ""
                app.downloadManager.activeDownloads.collect { downloads ->
                    val busy = downloads.any {
                        it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED
                    }
                    if (!busy) {
                        cancelItemNotifications(emptySet())
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        // Progress lines arrive many times a second: post at
                        // most ~1.5x/s, but always when an item starts/stops.
                        val shape = downloads.joinToString { it.id + it.status + it.postProcessing }
                        val now = System.currentTimeMillis()
                        if (shape != lastShape || now - lastPost >= 700) {
                            lastShape = shape
                            lastPost = now
                            notifyProgress(buildNotification(downloads))
                            postItemNotifications(downloads)
                        }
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
        cancelItemNotifications(emptySet())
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

    /** The download the foreground notification is about: first running, else first queued. */
    private fun primary(downloads: List<ActiveDownload>): ActiveDownload? =
        downloads.firstOrNull { it.status == DownloadStatus.RUNNING }
            ?: downloads.firstOrNull { it.status == DownloadStatus.QUEUED }

    /**
     * The foreground notification shows one download with its own Pause /
     * Cancel buttons (like Snaptube); every other running download gets its
     * own notification ([postItemNotifications]). With more than one active
     * download it also offers Pause all.
     */
    private fun buildNotification(downloads: List<ActiveDownload>): Notification {
        val active = downloads.filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED }
        val queued = active.count { it.status == DownloadStatus.QUEUED }
        val first = primary(downloads)
        val title = first?.title ?: getString(R.string.notif_waiting)
        val text = buildString {
            if (first != null) {
                append(if (first.status == DownloadStatus.RUNNING) itemText(first) else getString(R.string.notif_waiting))
            }
            val others = queued - (if (first?.status == DownloadStatus.QUEUED) 1 else 0)
            if (others > 0) {
                if (isNotEmpty()) append(" · ")
                append(getString(R.string.notif_queued_count, others))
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
        if (first != null) {
            builder.addAction(0, getString(if (first.seeding) R.string.torrent_stop_seeding else R.string.pause), itemAction(ACTION_PAUSE, first.id))
            builder.addAction(0, getString(R.string.cancel), itemAction(ACTION_CANCEL, first.id))
        }
        if (active.size > 1) {
            builder.addAction(0, getString(R.string.pause_all), serviceAction(ACTION_PAUSE_ALL, 11))
        }
        if (first == null || first.status != DownloadStatus.RUNNING || first.postProcessing || first.seeding) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (first.progress * 100).toInt(), false)
        }
        return builder.build()
    }

    private fun torrentText(item: ActiveDownload): String = when {
        item.seeding -> getString(R.string.torrent_seeding) + " · ↑ " + (item.uploadSpeedText ?: "0 B/s") +
            " · " + getString(R.string.torrent_peers, item.peers, item.seeds)
        item.postProcessing || item.torrentPhase == TorrentPhase.FINISHING -> getString(R.string.torrent_saving)
        item.torrentPhase == TorrentPhase.WAITING_WIFI -> getString(R.string.torrent_waiting_wifi)
        item.torrentPhase == TorrentPhase.METADATA -> getString(R.string.torrent_metadata)
        item.torrentPhase == TorrentPhase.CHECKING || item.torrentPhase == null -> getString(R.string.torrent_checking)
        else -> buildString {
            append(formatPercent(item.progress))
            append(" · ↓ ").append(item.speedText ?: "0 B/s")
            append(" · ↑ ").append(item.uploadSpeedText ?: "0 B/s")
            append(" · ").append(getString(R.string.torrent_peers, item.peers, item.seeds))
            item.etaSeconds.takeIf { it >= 0 }?.let { append(" · ").append(formatEta(it)) }
        }
    }

    private fun itemText(item: ActiveDownload): String =
        if (item.isTorrent) {
            torrentText(item)
        } else if (item.postProcessing) {
            getString(R.string.status_processing)
        } else {
            buildString {
                append(formatPercent(item.progress))
                item.speedText?.let { append(" · ").append(it) }
                item.etaSeconds.takeIf { it >= 0 }?.let { append(" · ").append(formatEta(it)) }
            }
        }

    private val postedItems = HashSet<Int>()

    private fun itemNotificationId(id: String) = ITEM_NOTIFICATION_BASE + (id.hashCode() and 0xFFFFF)

    /** One notification with Pause / Cancel per running download besides the primary one. */
    private fun postItemNotifications(downloads: List<ActiveDownload>) {
        val first = primary(downloads)
        val others = downloads.filter { it.status == DownloadStatus.RUNNING && it.id != first?.id }
        val keep = HashSet<Int>()
        if (canNotify(this)) {
            for (item in others) {
                val nid = itemNotificationId(item.id)
                keep += nid
                val b = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(item.title)
                    .setContentText(itemText(item))
                    .setContentIntent(openAppIntent(this))
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    .addAction(0, getString(if (item.seeding) R.string.torrent_stop_seeding else R.string.pause), itemAction(ACTION_PAUSE, item.id))
                    .addAction(0, getString(R.string.cancel), itemAction(ACTION_CANCEL, item.id))
                when {
                    item.seeding -> Unit
                    item.postProcessing -> b.setProgress(0, 0, true)
                    else -> b.setProgress(100, (item.progress * 100).toInt(), false)
                }
                try {
                    NotificationManagerCompat.from(this).notify(nid, b.build())
                    postedItems += nid
                } catch (_: SecurityException) {
                }
            }
        }
        cancelItemNotifications(keep)
    }

    private fun cancelItemNotifications(keep: Set<Int>) {
        val nm = NotificationManagerCompat.from(this)
        val gone = postedItems.filter { it !in keep }
        gone.forEach { nm.cancel(it) }
        postedItems.removeAll(gone.toSet())
    }

    /** Pause / Cancel for one download (unique request code + data per item). */
    private fun itemAction(action: String, id: String): PendingIntent =
        PendingIntent.getService(
            this,
            (action + id).hashCode(),
            Intent(this, DownloadService::class.java)
                .setAction(action)
                .setData(android.net.Uri.parse("ddl-item://$id"))
                .putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
        const val ACTION_PAUSE = "com.amyrmo.ddl.PAUSE_ONE"
        const val ACTION_CANCEL = "com.amyrmo.ddl.CANCEL_ONE"
        const val EXTRA_ID = "download_id"
        private const val ITEM_NOTIFICATION_BASE = 0x200000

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
        fun notifyFinished(
            context: Context,
            id: String,
            title: String,
            success: Boolean,
            heading: String? = null
        ) {
            if (!canNotify(context)) return
            val n = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(
                    heading ?: context.getString(if (success) R.string.notif_done_title else R.string.notif_failed_title)
                )
                .setContentText(title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(title))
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
