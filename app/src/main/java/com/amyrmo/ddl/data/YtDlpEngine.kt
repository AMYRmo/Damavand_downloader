package com.amyrmo.ddl.data

import android.content.Context
import android.os.Environment
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.mapper.VideoInfo
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.model.VideoFormatInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Thin wrapper around youtubedl-android (yt-dlp + bundled Python + ffmpeg).
 *
 * Engine choice, pinned: io.github.junkfood02.youtubedl-android:library
 * 0.18.1, which bundles yt-dlp 2025.11.12. It is the maintained continuation
 * of yausername/youtubedl-android (last release 2025-11-16) and is what Seal
 * uses. No site list is hardcoded anywhere: every URL goes straight to
 * yt-dlp, so YouTube, Instagram, TikTok, X, Facebook, SoundCloud, Twitch,
 * Reddit, Vimeo and every other yt-dlp extractor work the same way.
 */
class YtDlpEngine(private val context: Context) {

    @Volatile
    var initialized: Boolean = false
        private set

    @Volatile
    var initError: String? = null
        private set

    /** One-time init: extracts the yt-dlp binary, Python and ffmpeg. Slow on first launch. */
    suspend fun init() = withContext(Dispatchers.IO) {
        if (initialized) return@withContext
        try {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            initialized = true
        } catch (e: YoutubeDLException) {
            initError = e.message
        }
    }

    fun ytDlpVersion(): String? {
        return try {
            YoutubeDL.getInstance().version(context)
        } catch (e: Exception) {
            null
        }
    }

    /** Downloads the newest yt-dlp binary from the stable channel. */
    suspend fun updateYtDlp(): YoutubeDL.UpdateStatus? = withContext(Dispatchers.IO) {
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
    }

    /** Fetches metadata for a URL (title, thumbnail, duration, formats). */
    suspend fun getInfo(url: String): VideoDetails = withContext(Dispatchers.IO) {
        checkInitialized()
        val info: VideoInfo = YoutubeDL.getInstance().getInfo(url)
        info.toDetails(url)
    }

    /**
     * Runs a download. The callback receives progress 0..1, ETA seconds
     * (-1 when unknown) and the raw yt-dlp line (used for the speed text).
     * Returns the final file path on success, or null when yt-dlp exited
     * without producing a file we can find.
     *
     * Pause is implemented by destroying the process (see [cancel]); the
     * partial .part file stays on disk and yt-dlp resumes it on the next
     * run of the same request, so resume is a real re-execute, not a restart.
     */
    suspend fun download(
        url: String,
        format: FormatChoice,
        outputDir: File,
        processId: String,
        onProgress: (Float, Long, String) -> Unit
    ): String? = withContext(Dispatchers.IO) {
        checkInitialized()
        val startedAt = System.currentTimeMillis()
        val request = YoutubeDLRequest(url)
        request.addOption("--no-playlist")
        request.addOption("--no-mtime")
        request.addOption("--no-warnings")
        request.addOption("-f", format.ytDlpFormat)
        if (format is FormatChoice.Audio) {
            request.addOption("-x")
            request.addOption("--audio-format", format.audioFormat)
            request.addOption("--audio-quality", "0")
        }
        val template = outputDir.absolutePath + "/%(title).150B [%(id)s].%(ext)s"
        request.addOption("-o", template)
        // Print the final path after the move so we know exactly which file
        // was produced, even when the title was sanitised by yt-dlp.
        request.addOption("--print", "after_move:filepath")

        val response = YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
            onProgress(progress / 100f, eta, line)
        }
        if (response.exitCode != 0) {
            val detail = response.err.trim().takeIf { it.isNotEmpty() }
                ?: "yt-dlp exited with code ${response.exitCode}"
            throw YoutubeDLException(detail)
        }
        findProducedFile(response.out, outputDir, startedAt)
    }

    /** Kills the running yt-dlp process for [processId]. Partial files stay. */
    fun cancel(processId: String): Boolean {
        return try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (e: Exception) {
            false
        }
    }

    private fun checkInitialized() {
        if (!initialized) throw YoutubeDLException("yt-dlp is not initialised yet")
    }

    private fun VideoInfo.toDetails(url: String): VideoDetails {
        val formats = (formats ?: emptyList()).map {
            VideoFormatInfo(
                formatId = it.formatId ?: "",
                height = it.height,
                ext = it.ext,
                vcodec = it.vcodec,
                acodec = it.acodec,
                fileSizeApprox = it.fileSizeApproximate
            )
        }
        return VideoDetails(
            url = url,
            title = (fulltitle ?: title)?.trim().orEmpty().ifEmpty { url },
            uploader = uploader,
            durationSec = duration,
            thumbnailUrl = thumbnail,
            extractor = extractorKey ?: extractor,
            formats = formats
        )
    }

    /**
     * Finds the file yt-dlp produced: first the path it printed with
     * after_move:filepath, otherwise the newest file in the output dir
     * created after the download started.
     */
    private fun findProducedFile(stdout: String, outputDir: File, startedAt: Long): String? {
        val printed = stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(outputDir.absolutePath) }
            .mapNotNull { line -> File(line).takeIf { it.isFile } }
            .lastOrNull()
        if (printed != null) return printed.absolutePath
        return outputDir.listFiles()
            ?.filter { it.isFile && it.lastModified() >= startedAt - 1000 }
            ?.maxByOrNull { it.lastModified() }
            ?.absolutePath
    }

    companion object {
        /** Public Download/D_DL folder (scoped-storage safe: Download is writable). */
        fun defaultDownloadDir(): File {
            val downloads = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            return File(downloads, "D_DL").apply { if (!exists()) mkdirs() }
        }
    }
}
