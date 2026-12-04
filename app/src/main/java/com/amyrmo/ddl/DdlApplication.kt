package com.amyrmo.ddl

import android.app.Application
import androidx.room.Room
import com.amyrmo.ddl.data.DdlDatabase
import com.amyrmo.ddl.data.DownloadManager
import com.amyrmo.ddl.data.SettingsStore
import com.amyrmo.ddl.data.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application holder for the app-scoped singletons: the yt-dlp engine, the
 * download manager, the Room history database and the settings store.
 * The engine init is slow on first launch (binary extraction), so it runs
 * once here in the background.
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

    override fun onCreate() {
        super.onCreate()
        engine = YtDlpEngine(this)
        database = Room.databaseBuilder(this, DdlDatabase::class.java, "ddl.db")
            .fallbackToDestructiveMigration()
            .build()
        settingsStore = SettingsStore(this)
        downloadManager = DownloadManager(this, engine, database.historyDao())
        appScope.launch { engine.init() }
    }
}
