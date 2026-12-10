package com.amyrmo.ddl

import android.app.Application
import androidx.room.Room
import com.amyrmo.ddl.data.DdlDatabase
import com.amyrmo.ddl.data.DownloadManager
import com.amyrmo.ddl.data.SettingsStore
import com.amyrmo.ddl.data.TorrentManager
import com.amyrmo.ddl.data.YtDlpEngine
import com.amyrmo.ddl.service.DownloadService
import com.amyrmo.ddl.ui.messageRes
import com.amyrmo.ddl.util.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application holder for the app-scoped singletons: the yt-dlp engine, the
 * download manager, the Room database and the settings store. The engine
 * init is slow on first launch (binary extraction), so it runs once here in
 * the background; everything that needs it awaits [YtDlpEngine.awaitReady].
 */
class DdlApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var engine: YtDlpEngine
        private set

    lateinit var downloadManager: DownloadManager
        private set

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var database: DdlDatabase
        private set

    lateinit var torrentManager: TorrentManager
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        engine = YtDlpEngine(this, settingsStore)
        // A real migration: v1.0.0's fallbackToDestructiveMigration would
        // have erased the history on this schema change.
        database = Room.databaseBuilder(this, DdlDatabase::class.java, "ddl.db")
            .addMigrations(DdlDatabase.MIGRATION_1_2, DdlDatabase.MIGRATION_2_3)
            .build()
        downloadManager = DownloadManager(this, engine, database.historyDao(), settingsStore)
        torrentManager = TorrentManager(this, database.torrentDao(), database.historyDao(), settingsStore, downloadManager)
        downloadManager.torrents = torrentManager
        DownloadService.createChannels(this)
        appScope.launch { settingsStore.migrateFromDataStore() }
        appScope.launch { engine.init() }
        appScope.launch {
            downloadManager.finished.collect {
                val ctx = LocaleHelper.wrap(this@DdlApplication)
                if (it.success) {
                    DownloadService.notifyFinished(ctx, it.id, it.title, true)
                } else {
                    // "Title — This track is DRM-protected…": the reason, not
                    // just "failed"; a playlist batch reports once.
                    val reason = it.kind?.messageRes()?.let { r -> ctx.getString(r) }
                    val title = if (it.failedCount > 1) {
                        ctx.getString(R.string.notif_batch_failed_title, it.failedCount)
                    } else {
                        null
                    }
                    val text = listOfNotNull(it.title.takeIf { _ -> it.failedCount == 1 }, reason)
                        .joinToString(" — ")
                        .ifBlank { it.title }
                    DownloadService.notifyFinished(ctx, it.id, text, false, title)
                }
            }
        }
    }
}
