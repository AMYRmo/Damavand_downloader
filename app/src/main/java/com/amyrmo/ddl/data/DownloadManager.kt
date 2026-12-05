package com.amyrmo.ddl.data

import android.content.Context
import android.util.Log
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.PlaylistEntry
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.util.ProgressParser
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Emitted once per finished download (for the completion notification). */
data class FinishedEvent(val id: String, val title: String, val success: Boolean)

/**
 * Application-scoped owner of every download: a queue with a concurrency
 * limit, persisted in Room so queued/paused downloads survive process death.
 *
 * Each download works in its own private folder (files/work/<id>), so
 * pause keeps the .part file there, resume re-runs yt-dlp which continues it,
 * and cancel deletes exactly that folder. When yt-dlp finishes, the file is
 * published to shared storage by [MediaPublisher].
 *
 * Races fixed from v1.0.0:
 *  - pause set PAUSED only after killing the process, so the failing
 *    process could be recorded as FAILED first;
 *  - cancel removed the row, then the dying job wrote a FAILED record
 *    over the CANCELLED one;
 *  - resume could start a second yt-dlp on the same .part file while the
 *    killed one was still exiting (now it waits for the old job);
 *  - a "Process ID already exists" error on quick pause/resume (each run
 *    now uses a fresh process id).
 */
class DownloadManager(
    private val context: Context,
    private val engine: YtDlpEngine,
    private val historyDao: DownloadHistoryDao,
    private val settings: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val processIds = ConcurrentHashMap<String, String>()

    /** Ids the user stopped on purpose (pause / cancel): their errors are not failures. */
    private val stopRequested = ConcurrentHashMap.newKeySet<String>()

    private val _activeDownloads = MutableStateFlow<List<ActiveDownload>>(emptyList())
    val activeDownloads: StateFlow<List<ActiveDownload>> = _activeDownloads.asStateFlow()

    private val _finished = MutableSharedFlow<FinishedEvent>(extraBufferCapacity = 16)
    val finished: SharedFlow<FinishedEvent> = _finished.asSharedFlow()

    private val workRoot: File get() = File(context.filesDir, "work")

    init {
        scope.launch { restore() }
        // A higher concurrency limit should start waiting items right away.
        scope.launch { settings.maxConcurrent.drop(1).collect { pump() } }
    }

    /** Puts unfinished downloads from the last run back in the list, paused. */
    private suspend fun restore() {
        val rows = try {
            historyDao.unfinished()
        } catch (e: Exception) {
            Log.w(TAG, "restore failed", e)
            return
        }
        if (rows.isEmpty()) return
        val restored = rows.map { r ->
            val status = if (r.status == DownloadStatus.FAILED.name) DownloadStatus.FAILED else DownloadStatus.PAUSED
            ActiveDownload(
                id = r.id,
                url = r.url,
                title = r.title,
                uploader = r.uploader,
                thumbnailUrl = r.thumbnailUrl,
                durationSec = r.durationSec,
                format = FormatChoice.fromKey(r.formatKey),
                status = status,
                progress = r.progress,
                error = r.error,
                createdAt = r.createdAt
            )
        }
        _activeDownloads.update { current ->
            val ids = current.map { it.id }.toSet()
            restored.filter { it.id !in ids } + current
        }
        restored.forEach { persist(it) }
    }

    fun enqueue(details: VideoDetails, format: FormatChoice) {
        enqueueItems(
            listOf(
                newItem(details.url, details.title, details.uploader, details.thumbnailUrl, details.durationSec, format)
            )
        )
    }

    fun enqueueEntries(entries: List<PlaylistEntry>, format: FormatChoice) {
        val now = System.currentTimeMillis()
        enqueueItems(
            entries.mapIndexed { i, e ->
                newItem(e.url, e.title, e.uploader, e.thumbnailUrl, e.durationSec, format)
                    .copy(createdAt = now + i)
            }
        )
    }

    private fun newItem(
        url: String,
        title: String,
        uploader: String?,
        thumb: String?,
        duration: Int,
        format: FormatChoice
    ) = ActiveDownload(
        id = UUID.randomUUID().toString(),
        url = url,
        title = title,
        uploader = uploader,
        thumbnailUrl = thumb,
        durationSec = duration,
        format = format,
        status = DownloadStatus.QUEUED
    )

    private fun enqueueItems(items: List<ActiveDownload>) {
        if (items.isEmpty()) return
        _activeDownloads.update { it + items }
        scope.launch {
            items.forEach { persist(it) }
            pump()
        }
    }

    fun pause(id: String) {
        val item = find(id) ?: return
        if (item.status != DownloadStatus.RUNNING && item.status != DownloadStatus.QUEUED) return
        // State first, then kill: the dying process must already see PAUSED.
        stopRequested += id
        updateItem(id) { it.copy(status = DownloadStatus.PAUSED, speedText = null, etaSeconds = -1) }
        processIds[id]?.let { engine.cancel(it) }
        scope.launch {
            find(id)?.let { persist(it) }
            pump()
        }
    }

    fun pauseAll() {
        _activeDownloads.value
            .filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED }
            .forEach { pause(it.id) }
    }

    fun resume(id: String) {
        val item = find(id) ?: return
        if (item.status != DownloadStatus.PAUSED && item.status != DownloadStatus.FAILED) return
        updateItem(id) { it.copy(status = DownloadStatus.QUEUED, error = null) }
        scope.launch {
            find(id)?.let { persist(it) }
            pump()
        }
    }

    fun retry(id: String) = resume(id)

    fun cancel(id: String) {
        find(id) ?: return
        stopRequested += id
        processIds[id]?.let { engine.cancel(it) }
        _activeDownloads.update { list -> list.filterNot { it.id == id } }
        scope.launch {
            jobs[id]?.join()
            File(workRoot, id).deleteRecursively()
            historyDao.deleteById(id)
            stopRequested -= id
            pump()
        }
    }

    fun cancelAll() {
        _activeDownloads.value.filter { it.status != DownloadStatus.COMPLETED }.forEach { cancel(it.id) }
    }

    /** Removes a finished or failed row from the list (completed ones stay in the library). */
    fun dismiss(id: String) {
        val item = find(id) ?: return
        if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.QUEUED) return
        _activeDownloads.update { list -> list.filterNot { it.id == id } }
        if (item.status != DownloadStatus.COMPLETED) {
            scope.launch {
                File(workRoot, id).deleteRecursively()
                historyDao.deleteById(id)
            }
        }
    }

    fun clearFinished() {
        _activeDownloads.update { list -> list.filterNot { it.status == DownloadStatus.COMPLETED } }
    }

    /** Starts queued items while fewer than the limit are running. */
    private suspend fun pump() = lock.withLock {
        val limit = settings.maxConcurrent.value.coerceAtLeast(1)
        val list = _activeDownloads.value
        var running = list.count { it.status == DownloadStatus.RUNNING }
        for (item in list) {
            if (running >= limit) break
            if (item.status != DownloadStatus.QUEUED) continue
            if (jobs[item.id]?.isActive == true) continue
            running++
            updateItem(item.id) { it.copy(status = DownloadStatus.RUNNING, postProcessing = false) }
            launchRun(item.id)
        }
    }

    private fun launchRun(id: String) {
        val previous = jobs[id]
        val job = scope.launch(Dispatchers.IO) {
            // Never run two yt-dlp processes on the same .part file.
            previous?.join()
            stopRequested -= id
            runOne(id)
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id, job)
            scope.launch { pump() }
        }
    }

    private suspend fun runOne(id: String) {
        val item = find(id) ?: return
        if (item.status != DownloadStatus.RUNNING) return
        val processId = "ddl-$id-${System.nanoTime()}"
        processIds[id] = processId
        val multiPart = item.format !is FormatChoice.Audio && item.format.ytDlpFormat.contains('+')
        val workDir = File(workRoot, id)
        var lastPersist = 0L
        var seenProgress = false
        updateItem(id) { it.copy(partIndex = 0) }
        try {
            persist(find(id) ?: item)
            val produced = engine.download(item.url, item.format, workDir, processId) { line ->
                val u = ProgressParser.parse(line) ?: return@download
                updateItem(id) { cur ->
                    if (cur.status != DownloadStatus.RUNNING) return@updateItem cur
                    var part = cur.partIndex
                    if (u.newPart && seenProgress) part++
                    if ((u.partProgress ?: 0f) > 0f) seenProgress = true
                    val partCount = if (multiPart) 2 else 1
                    val overall = u.partProgress?.let { p ->
                        ((part.coerceAtMost(partCount - 1) + p) / partCount).coerceIn(0f, 1f)
                    }
                    cur.copy(
                        partIndex = part,
                        // Monotonic: never jump back (e.g. resumed fragments).
                        progress = overall?.let { maxOf(it, cur.progress) }
                            ?: cur.progress,
                        speedText = u.speed ?: cur.speedText,
                        etaSeconds = u.etaSeconds ?: cur.etaSeconds,
                        postProcessing = u.postProcessing || (cur.postProcessing && u.partProgress == null)
                    )
                }
                val now = System.currentTimeMillis()
                if (now - lastPersist > 5000) {
                    lastPersist = now
                    find(id)?.let { scope.launch { persist(it) } }
                }
            }
            if (id in stopRequested) return
            updateItem(id) { it.copy(postProcessing = true) }
            val published = MediaPublisher.publish(
                context, produced, settings.folderName.value, settings.treeUri.value
            )
            workDir.deleteRecursively()
            val done = find(id) ?: return
            val record = done.toRecord(DownloadStatus.COMPLETED).copy(
                filePath = published.path,
                mediaUri = published.uri.toString(),
                mimeType = published.mime,
                fileSizeBytes = published.size,
                progress = 1f
            )
            historyDao.insert(record)
            updateItem(id) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    postProcessing = false,
                    filePath = published.path ?: published.uri.toString(),
                    speedText = null,
                    etaSeconds = -1
                )
            }
            _finished.tryEmit(FinishedEvent(id, done.title, true))
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // A killed process surfaces as an exception: pause/cancel are not failures.
            if (id in stopRequested) return
            val message = when (e) {
                is EngineException -> e.message ?: "download_failed"
                is YoutubeDL.CanceledException -> return
                is InterruptedException -> "interrupted"
                else -> e.message ?: "download_failed"
            }
            updateItem(id) {
                it.copy(status = DownloadStatus.FAILED, error = message, speedText = null, postProcessing = false)
            }
            find(id)?.let { persist(it) }
            _finished.tryEmit(FinishedEvent(id, item.title, false))
        } finally {
            processIds.remove(id, processId)
        }
    }

    private suspend fun persist(item: ActiveDownload) {
        if (item.status == DownloadStatus.COMPLETED) return
        try {
            historyDao.insert(item.toRecord(item.status))
        } catch (e: Exception) {
            Log.w(TAG, "persist failed", e)
        }
    }

    private fun find(id: String) = _activeDownloads.value.firstOrNull { it.id == id }

    private fun updateItem(id: String, transform: (ActiveDownload) -> ActiveDownload) {
        _activeDownloads.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun ActiveDownload.toRecord(status: DownloadStatus) = DownloadRecord(
        id = id,
        url = url,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationSec = durationSec,
        formatLabel = format.label,
        filePath = null,
        fileSizeBytes = 0L,
        status = status.name,
        createdAt = createdAt,
        formatKey = format.key,
        uploader = uploader,
        progress = progress,
        error = error
    )

    companion object {
        private const val TAG = "DDL-Downloads"
    }
}
