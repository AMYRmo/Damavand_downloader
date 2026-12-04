package com.amyrmo.ddl.data

import android.content.Context
import android.media.MediaScannerConnection
import com.yausername.youtubedl_android.YoutubeDLException
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.util.parseSpeedFromLine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Application-scoped owner of every download. Runs yt-dlp on IO, keeps the
 * live state in a StateFlow (the UI and the foreground service both read
 * it), and writes a Room record when a download ends.
 *
 * Pause = destroy the yt-dlp process and keep the .part file; resume =
 * re-run the same request, which yt-dlp continues from the .part file.
 * Cancel = destroy the process and delete the partial file.
 */
class DownloadManager(
    private val context: Context,
    private val engine: YtDlpEngine,
    private val historyDao: DownloadHistoryDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = mutableMapOf<String, Job>()

    private val _activeDownloads = MutableStateFlow<List<ActiveDownload>>(emptyList())
    val activeDownloads: StateFlow<List<ActiveDownload>> = _activeDownloads.asStateFlow()

    fun downloadDir(): File = YtDlpEngine.defaultDownloadDir()

    fun startDownload(details: VideoDetails, format: FormatChoice) {
        val id = UUID.randomUUID().toString()
        val item = ActiveDownload(
            id = id,
            url = details.url,
            title = details.title,
            thumbnailUrl = details.thumbnailUrl,
            durationSec = details.durationSec,
            format = format,
            status = DownloadStatus.QUEUED
        )
        _activeDownloads.update { it + item }
        runDownload(item)
    }

    fun pause(id: String) {
        val item = _activeDownloads.value.firstOrNull { it.id == id } ?: return
        if (item.status != DownloadStatus.RUNNING && item.status != DownloadStatus.QUEUED) return
        engine.cancel(processIdFor(id))
        jobs.remove(id)?.cancel()
        updateItem(id) { it.copy(status = DownloadStatus.PAUSED) }
    }

    fun resume(id: String) {
        val item = _activeDownloads.value.firstOrNull { it.id == id } ?: return
        if (item.status != DownloadStatus.PAUSED && item.status != DownloadStatus.FAILED) return
        updateItem(id) { it.copy(status = DownloadStatus.QUEUED, error = null) }
        runDownload(item)
    }

    fun retry(id: String) = resume(id)

    fun cancel(id: String) {
        val item = _activeDownloads.value.firstOrNull { it.id == id } ?: return
        engine.cancel(processIdFor(id))
        jobs.remove(id)?.cancel()
        // Delete partial files so a cancelled download leaves nothing behind.
        deletePartialFiles(item)
        scope.launch(Dispatchers.IO) {
            historyDao.insert(item.toRecord(DownloadStatus.CANCELLED, null))
        }
        _activeDownloads.update { list -> list.filterNot { it.id == id } }
    }

    fun dismissFinished(id: String) {
        _activeDownloads.update { list -> list.filterNot { it.id == id } }
    }

    private fun runDownload(item: ActiveDownload) {
        val processId = processIdFor(item.id)
        val job = scope.launch(Dispatchers.IO) {
            updateItem(item.id) { it.copy(status = DownloadStatus.RUNNING, progress = 0f) }
            try {
                val outputDir = downloadDir()
                val path = engine.download(
                    url = item.url,
                    format = item.format,
                    outputDir = outputDir,
                    processId = processId
                ) { progress, eta, line ->
                    updateItem(item.id) {
                        it.copy(
                            progress = progress,
                            etaSeconds = eta,
                            speedText = parseSpeedFromLine(line)
                        )
                    }
                }
                val file = path?.let { File(it) }
                val size = file?.takeIf { it.isFile }?.length() ?: 0L
                if (file != null) {
                    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
                }
                updateItem(item.id) {
                    it.copy(status = DownloadStatus.COMPLETED, progress = 1f, filePath = path)
                }
                historyDao.insert(item.toRecord(DownloadStatus.COMPLETED, path, size))
            } catch (e: Exception) {
                // A destroyed process surfaces as an interruption: if the
                // item was paused by the user, that is not a failure.
                val current = _activeDownloads.value.firstOrNull { it.id == item.id }
                if (current?.status == DownloadStatus.PAUSED) return@launch
                val message = when (e) {
                    is YoutubeDLException -> e.message ?: "yt-dlp failed"
                    is InterruptedException -> "interrupted"
                    else -> e.message ?: "download failed"
                }
                updateItem(item.id) {
                    it.copy(status = DownloadStatus.FAILED, error = message)
                }
                historyDao.insert(item.toRecord(DownloadStatus.FAILED, null))
            }
        }
        jobs[item.id] = job
        job.invokeOnCompletion { jobs.remove(item.id) }
    }

    private fun deletePartialFiles(item: ActiveDownload) {
        val dir = downloadDir()
        val base = item.title.take(150)
        dir.listFiles()
            ?.filter { it.name.startsWith(base) && (it.name.endsWith(".part") || it.name.endsWith(".temp")) }
            ?.forEach { it.delete() }
        // Also drop any .part file for this title regardless of the prefix
        // match, by scanning for the video id in the name is unreliable, so
        // the prefix match above is the best safe heuristic.
    }

    private fun updateItem(id: String, transform: (ActiveDownload) -> ActiveDownload) {
        _activeDownloads.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun ActiveDownload.toRecord(
        status: DownloadStatus,
        path: String?,
        size: Long = 0L
    ): DownloadRecord {
        return DownloadRecord(
            id = id,
            url = url,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationSec = durationSec,
            formatLabel = format.label,
            filePath = path,
            fileSizeBytes = size,
            status = status.name,
            createdAt = createdAt
        )
    }

    private fun processIdFor(downloadId: String): String = "ddl-$downloadId"
}
