package com.amyrmo.ddl.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.TorrentFileEntry
import com.amyrmo.ddl.model.TorrentMeta
import com.amyrmo.ddl.model.TorrentPhase
import com.amyrmo.ddl.util.formatSpeed
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.torrent_flags_t

/**
 * Torrent downloads (1.3.0) on libtorrent4j (libtorrent 2.1).
 *
 * Torrents live in the same queue as yt-dlp downloads ([DownloadManager]'s
 * list), so the Downloads tab, the foreground service and the per-item
 * notifications with Pause / Cancel work for them unchanged.
 *
 * Storage: libtorrent needs a real path, so a torrent downloads into
 * files/torrents/data/<id>/. When the selected files are complete they are
 * published with [MediaPublisher] (Download/<folder>/… or the SAF folder,
 * same as every other download) and appear in the Library. Seeding (off by
 * default) keeps the private copy and uploads until the user stops it.
 *
 * Restart: the .torrent and libtorrent resume data are kept per torrent and
 * the row in Room; after an app restart unfinished torrents come back paused
 * (like the yt-dlp queue) and resume without re-downloading.
 *
 * The libtorrent session only runs while a torrent (or a magnet lookup) needs
 * it, and is stopped again after it has been idle for a while.
 */
class TorrentManager(
    private val context: Context,
    private val dao: TorrentDao,
    private val historyDao: DownloadHistoryDao,
    private val settings: SettingsStore,
    private val downloads: DownloadManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(context.filesDir, "torrents")
    private val sessionLock = Any()

    @Volatile
    private var session: SessionManager? = null
    private val handles = ConcurrentHashMap<String, TorrentHandle>()
    private val records = ConcurrentHashMap<String, TorrentRecord>()
    private val finishing = ConcurrentHashMap.newKeySet<String>()

    /** The finishing (publish) job per id: cancel() waits for it. */
    private val finishJobs = ConcurrentHashMap<String, Job>()

    /** Torrents removed by the user meanwhile, with their "keep files" answer. */
    private val cancelRequests = ConcurrentHashMap<String, Boolean>()
    private val fetching = AtomicInteger(0)
    private val dbLock = Mutex()
    private var pollJob: Job? = null
    private var idleStopJob: Job? = null

    /** Default network is Wi-Fi / Ethernet / unmetered (for "Wi-Fi only"). */
    @Volatile
    private var onWifi = true

    /**
     * False when the native library is missing for this ABI (x86 emulator)
     * or fails to load: torrents then show an error instead of crashing.
     */
    val available: Boolean by lazy {
        try {
            System.loadLibrary("torrent4j")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "libtorrent4j native library not available", t)
            false
        }
    }

    init {
        scope.launch { restore() }
        watchNetwork()
        scope.launch {
            merge(settings.torrentMaxDown.drop(1), settings.torrentMaxUp.drop(1)).collect { applySettings() }
        }
        scope.launch { settings.torrentDht.drop(1).collect { applySettings() } }
        scope.launch { settings.torrentWifiOnly.drop(1).collect { applyNetworkState() } }
        // "Seed after download" switched off: stop the torrents seeding now
        // (1.3.0 kept them uploading until each was stopped by hand).
        scope.launch {
            settings.torrentSeed.drop(1).collect { seed ->
                if (!seed) {
                    downloads.activeDownloads.value
                        .filter { it.isTorrent && it.seeding }
                        .forEach { stopSeeding(it.id) }
                }
            }
        }
    }

    // ---- metadata --------------------------------------------------------

    /** Asks peers / DHT for the torrent of a magnet link (up to ~90 s). */
    suspend fun fetchMagnet(uri: String): TorrentMeta = withContext(Dispatchers.IO) {
        requireAvailable()
        try {
            AddTorrentParams.parseMagnetUri(uri)
        } catch (e: Exception) {
            throw EngineException("torrent_bad_magnet")
        }
        if (settings.torrentWifiOnly.value && !onWifi) throw EngineException("torrent_wifi_only")
        fetching.incrementAndGet()
        try {
            val sm = ensureSession()
            val tmp = File(root, "tmp").apply { mkdirs() }
            val bytes = sm.fetchMagnet(uri, MAGNET_TIMEOUT_S, tmp)
                ?: throw EngineException("torrent_no_metadata")
            parse(bytes, uri)
        } finally {
            fetching.decrementAndGet()
            scheduleIdleStop()
        }
    }

    /** A .torrent picked in the file picker / opened from another app. */
    suspend fun fetchTorrentFile(uri: Uri): TorrentMeta = withContext(Dispatchers.IO) {
        requireAvailable()
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
        } catch (e: EngineException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: throw EngineException("torrent_bad_file")
        parse(bytes, null)
    }

    /** A .torrent link (browser download / pasted URL), fetched with the browser cookies. */
    suspend fun fetchTorrentUrl(url: String, userAgent: String? = null): TorrentMeta = withContext(Dispatchers.IO) {
        requireAvailable()
        val bytes = try {
            // Redirects are followed by hand: HttpURLConnection does not
            // follow http -> https, so 1.3.0 failed on such .torrent links.
            var current = url
            var result: ByteArray? = null
            var hops = 0
            while (result == null) {
                val conn = URL(current).openConnection() as HttpURLConnection
                conn.connectTimeout = 20_000
                conn.readTimeout = 30_000
                conn.instanceFollowRedirects = false
                userAgent?.let { conn.setRequestProperty("User-Agent", it) }
                runCatching { CookieManager.getInstance().getCookie(current) }.getOrNull()
                    ?.let { conn.setRequestProperty("Cookie", it) }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val next = TorrentLogic.redirectTarget(current, conn.getHeaderField("Location"))
                        if (next == null || ++hops > MAX_REDIRECTS) throw EngineException("torrent_download_failed")
                        current = next
                        continue
                    }
                    if (code !in 200..299) throw EngineException("torrent_bad_file")
                    result = conn.inputStream.use { readLimited(it) }
                } finally {
                    conn.disconnect()
                }
            }
            result
        } catch (e: EngineException) {
            throw e
        } catch (e: Exception) {
            throw EngineException("torrent_download_failed")
        }
        parse(bytes, null)
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_TORRENT_FILE) throw EngineException("torrent_bad_file")
        }
        return out.toByteArray()
    }

    private fun parse(bytes: ByteArray, magnet: String?): TorrentMeta {
        val ti = try {
            TorrentInfo.bdecode(bytes)
        } catch (e: Exception) {
            throw EngineException("torrent_bad_file")
        }
        if (!ti.isValid) throw EngineException("torrent_bad_file")
        val fs = ti.files()
        val files = (0 until fs.numFiles())
            .filterNot { fs.padFileAt(it) }
            .map { TorrentFileEntry(it, fs.filePath(it), fs.fileSize(it)) }
        if (files.isEmpty()) throw EngineException("torrent_bad_file")
        return TorrentMeta(
            name = ti.name().ifBlank { ti.infoHash().toHex() },
            infoHash = ti.infoHash().toHex().lowercase(),
            totalSize = files.sumOf { it.size },
            files = files,
            torrentBytes = bytes,
            magnet = magnet
        )
    }

    private fun requireAvailable() {
        if (!available) throw EngineException("torrent_unsupported")
    }

    // ---- queue -----------------------------------------------------------

    fun isQueued(infoHash: String): Boolean =
        downloads.activeDownloads.value.any {
            it.isTorrent && it.infoHash == infoHash && it.status != DownloadStatus.COMPLETED
        }

    /** Starts downloading [selected] files of [meta]. False when already in the queue. */
    fun start(meta: TorrentMeta, selected: Set<Int>): Boolean {
        if (selected.isEmpty() || isQueued(meta.infoHash)) return false
        val id = UUID.randomUUID().toString()
        val wanted = meta.files.filter { it.index in selected }.sumOf { it.size }
        val record = TorrentRecord(
            id = id,
            infoHash = meta.infoHash,
            name = meta.name,
            magnet = meta.magnet,
            selectedFiles = selected.sorted().joinToString(","),
            totalBytes = wanted,
            status = DownloadStatus.RUNNING.name,
            progress = 0f,
            createdAt = System.currentTimeMillis(),
            error = null
        )
        records[id] = record
        downloads.addExternal(listOf(record.toItem(DownloadStatus.RUNNING, TorrentPhase.CHECKING)))
        scope.launch {
            try {
                root.mkdirs()
                writeAtomic(torrentFile(id), meta.torrentBytes)
                saveRecord(id)
                addToSession(id)
                ensurePolling()
            } catch (e: Exception) {
                fail(id, e.message ?: "torrent_failed")
            }
        }
        return true
    }

    fun pause(id: String) {
        val item = downloads.findItem(id) ?: return
        if (item.seeding) {
            // "Pause" on a seeding torrent = stop seeding (it is already in the library).
            scope.launch { stopSeeding(id) }
            return
        }
        // Finished and being copied out: pausing now left the row PAUSED
        // (or PAUSED + seeding) after the files were already published.
        if (id in finishing) return
        downloads.updateExternal(id) {
            it.copy(status = DownloadStatus.PAUSED, speedText = null, uploadSpeedText = null, etaSeconds = -1, peers = 0, seeds = 0)
        }
        scope.launch {
            handles[id]?.let { th ->
                runCatching {
                    th.unsetFlags(TorrentFlags.AUTO_MANAGED)
                    th.pause()
                    th.saveResumeData()
                }
            }
            saveRecord(id)
        }
    }

    fun resume(id: String) {
        val item = downloads.findItem(id) ?: return
        if (item.status != DownloadStatus.PAUSED && item.status != DownloadStatus.FAILED) return
        if (!available) {
            fail(id, "torrent_unsupported")
            return
        }
        downloads.updateExternal(id) { it.copy(status = DownloadStatus.RUNNING, error = null, torrentPhase = TorrentPhase.CHECKING) }
        scope.launch {
            try {
                val th = handle(id)
                if (th != null) {
                    // Retry after a libtorrent error (disk full, file error):
                    // the error state must be cleared or resume() does nothing.
                    // A full disk also puts the torrent in upload mode, which
                    // libtorrent only leaves on its own after ~10 minutes.
                    runCatching { th.swig().clear_error() }
                    runCatching { th.unsetFlags(TorrentFlags.UPLOAD_MODE) }
                    th.unsetFlags(TorrentFlags.AUTO_MANAGED)
                    th.resume()
                } else {
                    addToSession(id)
                }
                saveRecord(id)
                ensurePolling()
            } catch (e: Exception) {
                fail(id, e.message ?: "torrent_failed")
            }
        }
    }

    /**
     * Removes the torrent. [keepFiles] publishes the files that are already
     * complete into the download folder (and the Library); partial files are
     * deleted either way.
     */
    fun cancel(id: String, keepFiles: Boolean) {
        val item = downloads.findItem(id) ?: return
        cancelRequests[id] = keepFiles
        val wasFinishing = id in finishing
        downloads.removeExternal(id)
        scope.launch {
            // All files done and being copied out: wait for that job (it
            // honours keepFiles). 1.3.0 raced it: the copy here made
            // duplicates and cleanup deleted the files under the other copy.
            finishJobs[id]?.join()
            var th = handle(id)
            // A seeding torrent is already published: just drop the private copy.
            // A finishing one publishes every selected file itself.
            if (keepFiles && !item.seeding && !wasFinishing && item.status != DownloadStatus.COMPLETED) {
                // Keeps the idle stop from closing the session mid-inspection.
                fetching.incrementAndGet()
                try {
                    if (th == null) th = loadForInspection(id)
                    val h = th
                    val rec = records[id]
                    if (h != null && rec != null) {
                        runCatching { h.unsetFlags(TorrentFlags.AUTO_MANAGED); h.pause(); h.flushCache() }
                        delay(800)
                        val ti = runCatching { h.torrentFile() }.getOrNull()
                            ?: runCatching { TorrentInfo(torrentFile(id)) }.getOrNull()
                        val progress = runCatching { h.fileProgress() }.getOrNull()
                        if (ti != null && progress != null) {
                            val complete = rec.selected.filter { i ->
                                i < progress.size && progress[i] >= ti.files().fileSize(i)
                            }.toSet()
                            if (complete.isNotEmpty()) publishAndRecord(id, rec, ti, complete, keepSource = false)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "keep files failed", e)
                } finally {
                    fetching.decrementAndGet()
                }
            }
            handles.remove(id)
            th?.let { h -> runCatching { session?.remove(h) } }
            cleanup(id)
            scheduleIdleStop()
        }
    }

    /** Loads a paused torrent that is not in the session, to read its verified file progress. */
    private suspend fun loadForInspection(id: String): TorrentHandle? {
        runCatching { addToSession(id) }.onFailure { return null }
        repeat(30) {
            delay(500)
            val h = handle(id) ?: return@repeat
            val state = runCatching { h.status().state() }.getOrNull() ?: return@repeat
            if (state != TorrentStatus.State.CHECKING_RESUME_DATA && state != TorrentStatus.State.CHECKING_FILES) return h
        }
        return null
    }

    // ---- restore / persistence --------------------------------------------

    private suspend fun restore() {
        val rows = try {
            dao.all()
        } catch (e: Exception) {
            Log.w(TAG, "restore failed", e)
            return
        }
        val items = ArrayList<ActiveDownload>()
        for (r in rows) {
            if (r.status == STATUS_SEEDING || !torrentFile(r.id).isFile) {
                // A seeding torrent is already published; it is not resumed
                // after a restart. A row without its .torrent is unusable.
                cleanup(r.id)
                continue
            }
            records[r.id] = r
            val status = if (r.status == DownloadStatus.FAILED.name) DownloadStatus.FAILED else DownloadStatus.PAUSED
            items += r.toItem(status, null).copy(error = r.error)
        }
        downloads.addExternal(items)
    }

    private fun TorrentRecord.toItem(status: DownloadStatus, phase: TorrentPhase?) = ActiveDownload(
        id = id,
        url = magnet ?: "torrent:$infoHash",
        title = name,
        thumbnailUrl = null,
        durationSec = 0,
        format = FormatChoice.Best(),
        status = status,
        progress = progress,
        createdAt = createdAt,
        isTorrent = true,
        infoHash = infoHash,
        totalBytes = totalBytes,
        doneBytes = (totalBytes * progress).toLong(),
        torrentPhase = phase
    )

    private suspend fun saveRecord(id: String, statusOverride: String? = null) = dbLock.withLock {
        val rec = records[id] ?: return@withLock
        val item = downloads.findItem(id) ?: return@withLock
        val updated = rec.copy(
            status = statusOverride ?: TorrentLogic.recordStatus(item.status, item.seeding, STATUS_SEEDING),
            progress = item.progress,
            error = item.error
        )
        records[id] = updated
        try {
            dao.insert(updated)
        } catch (e: Exception) {
            Log.w(TAG, "save failed", e)
        }
    }

    private suspend fun cleanup(id: String) {
        records.remove(id)
        finishing.remove(id)
        cancelRequests.remove(id)
        dbLock.withLock { runCatching { dao.deleteById(id) } }
        dataDir(id).deleteRecursively()
        torrentFile(id).delete()
        resumeFile(id).delete()
    }

    private fun fail(id: String, message: String) {
        // Removed meanwhile (cancel), or already failed (libtorrent can
        // repeat a file error): no second notification.
        val item = downloads.findItem(id) ?: return
        if (item.status == DownloadStatus.FAILED) return
        downloads.updateExternal(id) {
            it.copy(status = DownloadStatus.FAILED, error = message, speedText = null, uploadSpeedText = null, postProcessing = false)
        }
        handles[id]?.let { th -> runCatching { th.unsetFlags(TorrentFlags.AUTO_MANAGED); th.pause() } }
        scope.launch { saveRecord(id) }
        val title = records[id]?.name ?: return
        downloads.emitFinished(FinishedEvent(id, title, false))
    }

    // ---- session -----------------------------------------------------------

    private fun ensureSession(): SessionManager {
        // Always under the lock: an unlocked fast path could hand out the
        // session the idle stop was just shutting down.
        synchronized(sessionLock) {
            session?.let { return it }
            requireAvailable()
            idleStopJob?.cancel()
            val sm = SessionManager(false)
            sm.addListener(listener)
            sm.start(SessionParams(buildSettings()))
            session = sm
            applyNetworkState()
            return sm
        }
    }

    private fun buildSettings(): SettingsPack {
        val sp = SettingsPack()
        sp.downloadRateLimit(settings.torrentMaxDown.value * 1024)
        sp.uploadRateLimit(settings.torrentMaxUp.value * 1024)
        sp.setEnableDht(settings.torrentDht.value)
        sp.activeDownloads(8)
        sp.activeSeeds(8)
        sp.activeLimit(16)
        sp.connectionsLimit(200)
        // Android 11+ blocks the netlink socket libtorrent's IP notifier
        // uses; it only spams errors there.
        sp.setBoolean(settings_pack.bool_types.enable_ip_notifier.swigValue(), false)
        return sp
    }

    private fun applySettings() {
        val sm = session ?: return
        runCatching { sm.applySettings(buildSettings()) }
    }

    private fun addToSession(id: String) {
        val rec = records[id] ?: throw EngineException("torrent_failed")
        val sm = ensureSession()
        val ti = TorrentInfo(torrentFile(id))
        val selected = rec.selected
        val priorities = Array(ti.numFiles()) { if (it in selected) Priority.DEFAULT else Priority.IGNORE }
        val dir = dataDir(id).apply { mkdirs() }
        val resume = resumeFile(id).takeIf { it.isFile && it.length() > 0 }
        sm.download(ti, dir, resume, priorities, null, torrent_flags_t())
        // The handle arrives with the ADD_TORRENT alert (async add).
    }

    private val listener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(
            AlertType.ADD_TORRENT.swig(),
            AlertType.SAVE_RESUME_DATA.swig(),
            AlertType.TORRENT_ERROR.swig(),
            AlertType.FILE_ERROR.swig()
        )

        override fun alert(alert: Alert<*>) {
            try {
                when (alert) {
                    is AddTorrentAlert -> onAdded(alert)
                    is SaveResumeDataAlert -> {
                        val id = idForHandle(alert.handle()) ?: return
                        // Fetching the magnet of a queued torrent adds a temporary
                        // copy (same info-hash, temp folder, no data): its resume
                        // data overwrote the real one and the download restarted.
                        if (!TorrentLogic.ownsSavePath(alert.params().savePath, dataDir(id).absolutePath)) return
                        val data = AddTorrentParams.writeResumeDataBuf(alert.params())
                        writeAtomic(resumeFile(id), data)
                    }
                    is TorrentErrorAlert -> {
                        val id = idForHandle(alert.handle()) ?: return
                        if (!ownsHandle(id, alert.handle())) return
                        fail(id, errorText(alert.error()))
                    }
                    is FileErrorAlert -> {
                        val id = idForHandle(alert.handle()) ?: return
                        if (!ownsHandle(id, alert.handle())) return
                        fail(id, errorText(alert.error()))
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "alert handling failed", t)
            }
        }
    }

    private fun onAdded(alert: AddTorrentAlert) {
        val th = alert.handle()
        if (!th.isValid) return
        val id = idForHash(th.infoHash().toHex())
        if (id == null) {
            // Cancelled before libtorrent finished adding it: nobody would
            // ever remove it, and it could start downloading on its own.
            val path = runCatching { th.savePath() }.getOrNull()
            runCatching { session?.remove(th) }
            path?.let { File(it) }?.takeIf { it.parentFile?.absolutePath == File(root, "data").absolutePath }
                ?.deleteRecursively()
            return
        }
        val err = alert.error()
        if (err.isError) {
            fail(id, errorText(err))
            return
        }
        handles[id] = th
        // Not auto-managed: libtorrent's queue would otherwise resume a
        // torrent the user paused.
        th.unsetFlags(TorrentFlags.AUTO_MANAGED)
        val item = downloads.findItem(id)
        if (item?.status == DownloadStatus.RUNNING) th.resume() else th.pause()
    }

    private fun errorText(e: org.libtorrent4j.ErrorCode): String =
        runCatching { e.message }.getOrNull()?.takeIf { it.isNotBlank() } ?: "torrent_failed"

    private fun ownsHandle(id: String, th: TorrentHandle): Boolean =
        TorrentLogic.ownsSavePath(runCatching { th.savePath() }.getOrNull(), dataDir(id).absolutePath)

    private fun idForHash(hex: String): String? {
        val h = hex.lowercase()
        return records.values.firstOrNull { it.infoHash == h }?.id
    }

    private fun idForHandle(th: TorrentHandle): String? =
        handles.entries.firstOrNull { it.value == th }?.key
            ?: runCatching { idForHash(th.infoHash().toHex()) }.getOrNull()

    private fun handle(id: String): TorrentHandle? {
        handles[id]?.takeIf { it.isValid }?.let { return it }
        val sm = session ?: return null
        val rec = records[id] ?: return null
        return runCatching { sm.find(Sha1Hash.parseHex(rec.infoHash)) }.getOrNull()?.also { handles[id] = it }
    }

    // ---- polling -------------------------------------------------------------

    private fun runningTorrents() = downloads.activeDownloads.value.filter {
        it.isTorrent && it.status == DownloadStatus.RUNNING
    }

    @Synchronized
    private fun ensurePolling() {
        if (pollJob != null) return
        idleStopJob?.cancel()
        pollJob = scope.launch {
            var tick = 0
            while (isActive) {
                var running: List<ActiveDownload>
                val stop = synchronized(this@TorrentManager) {
                    // Read inside the lock: a snapshot taken before it could
                    // miss a resume() that found pollJob still set, leaving
                    // that torrent RUNNING with nobody polling it.
                    running = runningTorrents()
                    if (running.isEmpty()) {
                        pollJob = null
                        true
                    } else {
                        false
                    }
                }
                if (stop) break
                for (item in running) {
                    try {
                        poll(item, tick)
                    } catch (t: Throwable) {
                        Log.w(TAG, "poll failed", t)
                    }
                }
                tick++
                delay(1000)
            }
            scheduleIdleStop()
        }
    }

    private fun poll(item: ActiveDownload, tick: Int) {
        val th = handle(item.id) ?: return
        val st = th.status()
        val wanted = st.totalWanted()
        val done = st.totalWantedDone()
        val down = st.downloadPayloadRate()
        val up = st.uploadPayloadRate()
        val waitingWifi = settings.torrentWifiOnly.value && !onWifi
        val state = st.state()
        val phase = when {
            item.seeding -> TorrentPhase.SEEDING
            waitingWifi -> TorrentPhase.WAITING_WIFI
            state == TorrentStatus.State.CHECKING_FILES || state == TorrentStatus.State.CHECKING_RESUME_DATA -> TorrentPhase.CHECKING
            state == TorrentStatus.State.DOWNLOADING_METADATA -> TorrentPhase.METADATA
            item.postProcessing -> TorrentPhase.FINISHING
            else -> TorrentPhase.DOWNLOADING
        }
        val progress = if (wanted > 0) (done.toFloat() / wanted).coerceIn(0f, 1f) else 0f
        val eta = if (down > 0 && wanted > done) (wanted - done) / down else -1L
        downloads.updateExternal(item.id) { cur ->
            if (cur.status != DownloadStatus.RUNNING) return@updateExternal cur
            cur.copy(
                progress = if (cur.seeding) 1f else progress,
                speedText = if (waitingWifi || cur.seeding) null else formatSpeed(down.toLong()),
                uploadSpeedText = if (waitingWifi) null else formatSpeed(up.toLong()),
                etaSeconds = if (cur.seeding || waitingWifi) -1 else eta,
                peers = st.numPeers(),
                seeds = st.numSeeds(),
                totalBytes = wanted.takeIf { it > 0 } ?: cur.totalBytes,
                doneBytes = done,
                torrentPhase = phase
            )
        }
        if (!item.seeding && !item.postProcessing && wanted > 0 && done >= wanted &&
            (st.isFinished || state == TorrentStatus.State.FINISHED || state == TorrentStatus.State.SEEDING)
        ) {
            onFinished(item.id)
            return
        }
        if (tick % 5 == 0) scope.launch { saveRecord(item.id) }
        if (tick % 60 == 30 && !item.seeding) runCatching { th.saveResumeData(TorrentHandle.ONLY_IF_MODIFIED) }
    }

    /** All selected files are verified: publish them, then stop or seed. */
    private fun onFinished(id: String) {
        if (!finishing.add(id)) return
        downloads.updateExternal(id) {
            it.copy(postProcessing = true, speedText = null, etaSeconds = -1, torrentPhase = TorrentPhase.FINISHING)
        }
        // Lazy + registered before it runs, so cancel() always finds it.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val th = handle(id)
            val rec = records[id]
            if (th == null || rec == null) {
                finishing.remove(id)
                return@launch
            }
            val seed = settings.torrentSeed.value
            try {
                runCatching {
                    if (seed) {
                        th.flushCache()
                    } else {
                        // Pausing flushes and closes the files.
                        th.unsetFlags(TorrentFlags.AUTO_MANAGED)
                        th.pause()
                    }
                }
                delay(1500)
                val ti = runCatching { th.torrentFile() }.getOrNull() ?: TorrentInfo(torrentFile(id))
                // Removed meanwhile: publish only when the user kept the files.
                val removed = downloads.findItem(id) == null
                if (removed && cancelRequests[id] != true) return@launch
                val count = publishAndRecord(id, rec, ti, rec.selected, keepSource = seed && !removed)
                if (count == 0) throw EngineException("no_output_file")
                // Removed while the files were copied: no seeding of an
                // invisible torrent; cancel() removes it from the session.
                if (seed && downloads.findItem(id) != null) {
                    downloads.updateExternal(id) {
                        it.copy(
                            seeding = true, postProcessing = false, progress = 1f,
                            torrentPhase = TorrentPhase.SEEDING, etaSeconds = -1
                        )
                    }
                    saveRecord(id, STATUS_SEEDING)
                } else {
                    handles.remove(id)
                    runCatching { session?.remove(th) }
                    downloads.updateExternal(id) {
                        it.copy(
                            status = DownloadStatus.COMPLETED, progress = 1f, postProcessing = false,
                            speedText = null, uploadSpeedText = null, etaSeconds = -1, peers = 0, seeds = 0,
                            torrentPhase = null
                        )
                    }
                    cleanup(id)
                    scheduleIdleStop()
                }
                downloads.emitFinished(FinishedEvent(id, rec.name, true))
            } catch (e: Exception) {
                Log.w(TAG, "finishing failed", e)
                finishing.remove(id)
                downloads.updateExternal(id) { it.copy(postProcessing = false) }
                fail(id, e.message ?: "torrent_failed")
            }
        }
        finishJobs[id] = job
        job.invokeOnCompletion { finishJobs.remove(id, job) }
        job.start()
    }

    private suspend fun stopSeeding(id: String) {
        val th = handles.remove(id)
        th?.let { h -> runCatching { session?.remove(h) } }
        downloads.updateExternal(id) {
            it.copy(
                status = DownloadStatus.COMPLETED, seeding = false, speedText = null, uploadSpeedText = null,
                peers = 0, seeds = 0, torrentPhase = null
            )
        }
        cleanup(id)
        scheduleIdleStop()
    }

    /**
     * Publishes [indices] of the torrent into the download folder and adds
     * Library rows (audio / video files, or the largest file when there is
     * no media). Returns how many files were published.
     */
    private suspend fun publishAndRecord(
        id: String,
        rec: TorrentRecord,
        ti: TorrentInfo,
        indices: Set<Int>,
        keepSource: Boolean
    ): Int {
        val fs = ti.files()
        val published = ArrayList<Pair<Int, PublishedFile>>()
        try {
            for (i in indices.sorted()) {
                if (i >= fs.numFiles() || fs.padFileAt(i)) continue
                val rel = fs.filePath(i)
                val src = File(dataDir(id), rel)
                if (!src.isFile) continue
                val subDir = File(rel).parent?.replace(File.separatorChar, '/')
                val p = MediaPublisher.publish(
                    context, src, settings.folderName.value, settings.treeUri.value,
                    subDir = subDir, keepSource = keepSource
                )
                published += i to p
            }
        } catch (e: Exception) {
            // E.g. disk full on the 3rd file: the first two were already
            // moved out of the private folder, so a retry skips them. 1.3.0
            // then never added them to the Library. Record them now.
            if (published.isNotEmpty()) runCatching { recordLibrary(id, rec, published) }
            throw e
        }
        if (published.isEmpty()) return 0
        recordLibrary(id, rec, published)
        return published.size
    }

    private suspend fun recordLibrary(id: String, rec: TorrentRecord, published: List<Pair<Int, PublishedFile>>) {
        val forLibrary = TorrentLogic.libraryPicks(published) { it.mime to it.size }
        val now = System.currentTimeMillis()
        forLibrary.forEachIndexed { n, (i, p) ->
            historyDao.insert(
                DownloadRecord(
                    id = "$id-$i",
                    url = rec.magnet ?: "torrent:${rec.infoHash}",
                    title = p.name,
                    thumbnailUrl = null,
                    durationSec = 0,
                    formatLabel = "Torrent",
                    filePath = p.path,
                    fileSizeBytes = p.size,
                    status = DownloadStatus.COMPLETED.name,
                    createdAt = now + n,
                    formatKey = DownloadRecord.FORMAT_KEY_TORRENT,
                    mediaUri = p.uri.toString(),
                    mimeType = p.mime,
                    uploader = rec.name,
                    progress = 1f
                )
            )
        }
    }

    // ---- idle stop -------------------------------------------------------

    private fun scheduleIdleStop() {
        idleStopJob?.cancel()
        idleStopJob = scope.launch {
            delay(IDLE_STOP_MS)
            if (fetching.get() > 0 || pollJob != null || runningTorrents().isNotEmpty()) return@launch
            val sm = synchronized(sessionLock) { session } ?: return@launch
            // Fresh resume data for every loaded (paused) torrent first.
            handles.values.forEach { th -> runCatching { th.saveResumeData() } }
            delay(1500)
            synchronized(sessionLock) {
                if (fetching.get() > 0 || pollJob != null || runningTorrents().isNotEmpty()) return@launch
                session = null
                handles.clear()
                // Stopped inside the lock: a new session started meanwhile
                // would otherwise run next to the one shutting down (two
                // sessions on the same listen port).
                runCatching {
                    sm.removeListener(listener)
                    sm.stop()
                }
            }
        }
    }

    // ---- Wi-Fi only ----------------------------------------------------

    private fun watchNetwork() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.activeNetwork?.let { n -> cm.getNetworkCapabilities(n)?.let { onWifi = isUnmetered(it) } }
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val now = isUnmetered(caps)
                    if (now != onWifi) {
                        onWifi = now
                        applyNetworkState()
                    }
                }

                override fun onLost(network: Network) {
                    onWifi = false
                    applyNetworkState()
                }
            })
        }.onFailure { Log.w(TAG, "network callback failed", it) }
    }

    private fun isUnmetered(caps: NetworkCapabilities): Boolean =
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

    private fun applyNetworkState() {
        val sm = session ?: return
        runCatching {
            if (settings.torrentWifiOnly.value && !onWifi) sm.pause() else sm.resume()
        }
    }

    // ---- files -------------------------------------------------------------

    private fun torrentFile(id: String) = File(root, "$id.torrent")
    private fun resumeFile(id: String) = File(root, "$id.resume")
    private fun dataDir(id: String) = File(root, "data/$id")

    private fun writeAtomic(target: File, data: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    companion object {
        private const val TAG = "DDL-Torrent"
        private const val STATUS_SEEDING = "SEEDING"
        private const val MAGNET_TIMEOUT_S = 90
        private const val MAX_TORRENT_FILE = 16 * 1024 * 1024
        private const val IDLE_STOP_MS = 60_000L
        private const val MAX_REDIRECTS = 5
    }
}
