package com.amyrmo.ddl.data

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import com.amyrmo.ddl.model.FetchResult
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.PlaylistEntry
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.util.FileNames
import com.amyrmo.ddl.util.TitleFallback
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface EngineState {
    data object Starting : EngineState
    data object Ready : EngineState
    data class Failed(val message: String) : EngineState
}

/** Thrown for errors that should be shown to the user as-is (already cleaned). */
class EngineException(message: String) : Exception(message)

/**
 * Thin wrapper around youtubedl-android (yt-dlp + bundled Python, ffmpeg and
 * aria2c). Pinned: io.github.junkfood02.youtubedl-android 0.18.1.
 * No site list is hardcoded: every URL goes straight to yt-dlp.
 */
class YtDlpEngine(
    private val context: Context,
    private val settings: SettingsStore
) {

    private val _state = MutableStateFlow<EngineState>(EngineState.Starting)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile
    var aria2cAvailable: Boolean = false
        private set

    /**
     * One-time init: extracts yt-dlp, Python, ffmpeg (and aria2c). Slow on
     * first launch. v1.0.0 only caught YoutubeDLException here, so any other
     * init error crashed the app from a background coroutine.
     */
    suspend fun init() = withContext(Dispatchers.IO) {
        if (_state.value == EngineState.Ready) return@withContext
        try {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            aria2cAvailable = try {
                Aria2c.getInstance().init(context)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "aria2c init failed", t)
                false
            }
            _state.value = EngineState.Ready
        } catch (t: Throwable) {
            Log.e(TAG, "engine init failed", t)
            _state.value = EngineState.Failed(t.message ?: t.toString())
        }
    }

    /** Suspends until init finished; throws when it failed. */
    suspend fun awaitReady() {
        val s = state.first { it !is EngineState.Starting }
        if (s is EngineState.Failed) throw EngineException(s.message)
    }

    fun ytDlpVersion(): String? = try {
        YoutubeDL.getInstance().versionName(context) ?: YoutubeDL.getInstance().version(context)
    } catch (_: Throwable) {
        null
    }

    /**
     * Downloads the newest yt-dlp. Returns true when a new version was
     * installed, false when already current. v1.0.0 could call this before
     * init finished (crash) and never refreshed the version shown afterwards.
     */
    suspend fun updateYtDlp(): Boolean = withContext(Dispatchers.IO) {
        awaitReady()
        val channel = if (settings.nightlyYtDlp.value) {
            YoutubeDL.UpdateChannel.NIGHTLY
        } else {
            YoutubeDL.UpdateChannel.STABLE
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
        status == YoutubeDL.UpdateStatus.DONE
    }

    // ---- cookies -------------------------------------------------------

    private fun cookiesFile() = File(context.filesDir, "cookies.txt")
    private fun webCookiesFile() = File(context.filesDir, "webcookies.txt")

    /** Copies a user-picked Netscape cookies.txt into private storage. */
    suspend fun importCookies(uri: Uri) = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw EngineException("cannot_read")
        val head = String(text, 0, minOf(text.size, 4096))
        if (!head.contains("\t") && !head.contains("Netscape", ignoreCase = true)) {
            throw EngineException("not_cookies")
        }
        cookiesFile().writeBytes(text)
        settings.setCookiesImported(true)
    }

    fun clearCookies() {
        cookiesFile().delete()
        webCookiesFile().delete()
        settings.setCookiesImported(false)
        try {
            CookieManager.getInstance().removeAllCookies(null)
        } catch (_: Throwable) {
        }
    }

    /** Saves the built-in browser's cookies for [url]'s site in Netscape format. */
    fun exportWebViewCookies(url: String) {
        try {
            val raw = CookieManager.getInstance().getCookie(url) ?: return
            val host = Uri.parse(url).host ?: return
            val parts = host.split('.')
            val base = if (parts.size >= 2) parts.takeLast(2).joinToString(".") else host
            val domain = ".$base"
            val expiry = System.currentTimeMillis() / 1000 + 365L * 24 * 3600
            val newLines = raw.split(";").mapNotNull {
                val kv = it.trim()
                val i = kv.indexOf('=')
                if (i <= 0) null else "$domain\tTRUE\t/\tTRUE\t$expiry\t${kv.substring(0, i)}\t${kv.substring(i + 1)}"
            }
            if (newLines.isEmpty()) return
            val f = webCookiesFile()
            val old = if (f.exists()) {
                f.readLines().filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("$domain\t") }
            } else {
                emptyList()
            }
            f.writeText("# Netscape HTTP Cookie File\n" + (old + newLines).joinToString("\n") + "\n")
        } catch (t: Throwable) {
            Log.w(TAG, "cookie export failed", t)
        }
    }

    /** [quiet] false keeps yt-dlp's warnings (a probe reads per-item DRM warnings from them). */
    private fun applyCommon(req: YoutubeDLRequest, quiet: Boolean = true) {
        val proxy = settings.proxy.value.trim()
        if (proxy.isNotEmpty()) req.addOption("--proxy", proxy)
        val cookies = cookiesFile()
        val web = webCookiesFile()
        if (settings.cookiesImported.value && cookies.isFile) {
            req.addOption("--cookies", cookies.absolutePath)
        } else if (settings.useBrowserCookies.value && web.isFile) {
            req.addOption("--cookies", web.absolutePath)
        }
        req.addOption("--socket-timeout", "20")
        if (quiet) req.addOption("--no-warnings")
    }

    // ---- metadata ------------------------------------------------------

    private suspend fun runJson(req: YoutubeDLRequest): JSONObject = runJsonWithErr(req).first

    /** Runs a -J request; returns the JSON and yt-dlp's stderr. */
    private suspend fun runJsonWithErr(
        req: YoutubeDLRequest,
        quiet: Boolean = true
    ): Pair<JSONObject, String> = withContext(Dispatchers.IO) {
        awaitReady()
        applyCommon(req, quiet)
        val processId = "info-" + UUID.randomUUID()
        // Cancelling the coroutine (new link, cleared card, next search) must
        // also kill yt-dlp: 1.2.0 left every abandoned Python process running
        // to the end, so fast re-searching stacked up several of them.
        val resp = coroutineScope {
            val finished = AtomicBoolean(false)
            // Runs on another IO thread while execute() blocks this one.
            val watcher = launch {
                try {
                    awaitCancellation()
                } finally {
                    // Qualified: a bare cancel(String) here is CoroutineScope.cancel.
                    if (!finished.get()) this@YtDlpEngine.cancel(processId)
                }
            }
            try {
                YoutubeDL.getInstance().execute(req, processId, null)
            } catch (e: YoutubeDL.CanceledException) {
                throw EngineException("cancelled")
            } catch (e: YoutubeDLException) {
                throw EngineException(cleanError(e.message))
            } finally {
                finished.set(true)
                watcher.cancel()
            }
        }
        val out = resp.out.trim()
        val start = out.indexOf('{')
        if (start < 0) throw EngineException(cleanError(resp.err))
        try {
            JSONObject(out.substring(start)) to resp.err.orEmpty()
        } catch (e: Exception) {
            throw EngineException(cleanError(resp.err.ifBlank { e.message }))
        }
    }

    /**
     * Full (not flat) metadata for up to [maxItems] items of [url] (a
     * playlist, or one video), without downloading anything. Used for
     * playlists whose flat listing has no titles (every SoundCloud set):
     * it fills in titles / artwork and tells which items can never be
     * downloaded (DRM, private, removed, geo-blocked) before they are queued,
     * and backfills the title of a failed download. Never bypasses DRM: a
     * DRM item is only reported as such.
     */
    suspend fun probe(url: String, maxItems: Int = PROBE_MAX_ITEMS, single: Boolean = false): List<ProbedItem> {
        val req = YoutubeDLRequest(url)
        req.addOption("-J")
        if (single) req.addOption("--no-playlist")
        // A DRM / geo-blocked item still returns its metadata, with a warning
        // naming the item, instead of failing the whole run.
        req.addOption("--ignore-no-formats-error")
        req.addOption("--ignore-errors")
        req.addOption("-I", "1:$maxItems")
        val (json, err) = runJsonWithErr(req, quiet = false)
        val problems = ErrorClassifier.itemProblems(err)
        val type = json.optString("_type", "video")
        val objects = if (type == "playlist" || type == "multi_video") {
            val arr = json.optJSONArray("entries") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        } else {
            listOf(json)
        }
        return objects.map { o ->
            val id = o.optString("id", "")
            val formats = o.optJSONArray("formats")
            val playable = (formats != null && formats.length() > 0) || o.optStringOrNull("url") != null
            ProbedItem(
                id = id,
                url = o.optStringOrNull("webpage_url") ?: o.optStringOrNull("original_url") ?: url,
                title = (o.optStringOrNull("track") ?: o.optStringOrNull("title"))?.trim(),
                uploader = o.optStringOrNull("uploader") ?: o.optStringOrNull("artist") ?: o.optStringOrNull("channel"),
                thumbnailUrl = bestThumbnail(o),
                durationSec = o.optDouble("duration", 0.0).let { if (it.isNaN()) 0 else it.toInt() },
                problem = problems[id] ?: if (playable) null else "no_formats"
            )
        }
    }

    /**
     * Resolves a URL to a single video or a playlist / channel (flat, so a
     * 500-video channel does not take minutes). A watch URL that also carries
     * &list= is treated as the single video.
     */
    suspend fun fetch(url: String): FetchResult {
        val req = YoutubeDLRequest(url)
        req.addOption("-J")
        req.addOption("--flat-playlist")
        if (isSingleVideoUrl(url)) req.addOption("--no-playlist")
        val json = runJson(req)
        val type = json.optString("_type", "video")
        return if (type == "playlist" || type == "multi_video") {
            val entries = parseEntries(json.optJSONArray("entries"))
            if (entries.isEmpty()) throw EngineException("empty_playlist")
            FetchResult.Playlist(
                url = json.optStringOrNull("webpage_url") ?: url,
                title = json.optStringOrNull("title") ?: url,
                uploader = json.optStringOrNull("uploader") ?: json.optStringOrNull("channel"),
                entries = entries
            )
        } else {
            FetchResult.Single(parseInfo(json, url))
        }
    }

    /** YouTube search through yt-dlp (ytsearchN:). */
    suspend fun search(query: String, count: Int = 20): List<PlaylistEntry> {
        val req = YoutubeDLRequest("ytsearch$count:$query")
        req.addOption("-J")
        req.addOption("--flat-playlist")
        val json = runJson(req)
        return parseEntries(json.optJSONArray("entries"))
    }

    private fun isSingleVideoUrl(url: String): Boolean =
        url.contains("watch?v=") || url.contains("youtu.be/") || url.contains("/shorts/")

    // ---- download ------------------------------------------------------

    /**
     * Runs a download into [workDir] (a private per-download folder, so
     * resume finds the .part file and cancel can delete everything). The
     * callback receives every raw output line; progress is parsed by the
     * caller with [ProgressParser]. Returns the produced media file.
     */
    suspend fun download(
        url: String,
        format: FormatChoice,
        workDir: File,
        processId: String,
        onLine: (String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        awaitReady()
        // A download paused under 1.3.2 has "Title [id].ext.part" here:
        // renamed to the new scheme so it resumes instead of restarting.
        FileNames.prepareWorkDir(workDir)
        val request = buildDownloadRequest(url, format, workDir)
        val response = try {
            YoutubeDL.getInstance().execute(request, processId) { _, _, line ->
                onLine(line)
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: YoutubeDLException) {
            throw EngineException(cleanError(e.message))
        }
        if (response.exitCode != 0) {
            throw EngineException(cleanError(response.err.ifBlank { "yt-dlp exited with code ${response.exitCode}" }))
        }
        findProducedFile(response.out, workDir)
            ?: throw EngineException("no_output_file")
    }

    fun buildDownloadRequest(url: String, format: FormatChoice, workDir: File): YoutubeDLRequest {
        val req = YoutubeDLRequest(url)
        applyCommon(req)
        req.addOption("--no-playlist")
        req.addOption("--no-mtime")
        req.addOption("--continue")
        // One progress line per update (no carriage-return redraws).
        req.addOption("--newline")
        // --print implies --quiet, which in v1.0.0 silenced every progress
        // line: the bar stayed at 0% for the whole download. --progress
        // brings the progress output back while keeping --print.
        req.addOption("--progress")
        // "Title.ext" (1.4.0; up to 1.3.2 "Title [id].ext"). The work dir is
        // private to this download, so names can't clash here; a clash in
        // the target folder is resolved when the file is published
        // ("Title (2).ext"), see MediaPublisher / FileNames.
        // Thumbnails and subtitles are embedded (never written beside the
        // file) and follow this template too.
        req.addOption("-o", File(workDir, FileNames.OUTPUT_TEMPLATE).absolutePath)
        // Print the final path after every post-processor (merge, extract
        // audio, embed) so we know exactly which file was produced.
        req.addOption("--print", "after_move:$FILEPATH_MARKER%(filepath)s")
        // Title / artist / artwork as soon as yt-dlp knows them, so a row
        // queued with only a URL (flat playlist entry) gets its real title.
        req.addOption("--print", "before_dl:$META_MARKER%(title)s\t%(uploader)s\t%(thumbnail)s")
        req.addOption("-f", format.ytDlpFormat)
        if (format is FormatChoice.Audio) {
            req.addOption("-x")
            req.addOption("--audio-format", format.audioFormat)
            // Fixed bitrate chosen by the user (128/192/256/320k); 1.1.0
            // always used VBR "0" with no choice.
            req.addOption("--audio-quality", "${format.bitrate}K")
        } else {
            // Prefer MP4/M4A streams so the merged file plays everywhere, and
            // merge into MP4 when the codecs allow it (MKV otherwise). v1.0.0
            // left merged YouTube downloads as WebM/MKV with no preference.
            // With "Prefer H.264" on, AVC wins over VP9/AV1 at the same
            // resolution (plays on every phone and TV); above 1080p YouTube
            // has no AVC, so the resolution still comes first.
            req.addOption("-S", if (settings.preferH264.value) "res,vcodec:h264,ext:mp4:m4a,acodec:aac" else "res,ext:mp4:m4a")
            req.addOption("--merge-output-format", "mp4/mkv")
            if (settings.subtitles.value) {
                req.addOption("--write-subs")
                req.addOption("--sub-langs", settings.subLangs.value.ifBlank { "fa,en.*" })
                req.addOption("--embed-subs")
            }
        }
        if (settings.embedMetadata.value) req.addOption("--embed-metadata")
        if (settings.embedThumbnail.value) {
            req.addOption("--embed-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
        }
        if (settings.useAria2c.value && aria2cAvailable) {
            // The library adds --summary-interval and the CA bundle itself
            // when it sees libaria2c.so in the command.
            req.addOption("--downloader", "libaria2c.so")
            req.addOption("--external-downloader-args", "aria2c:-x 8 -s 8 -k 1M")
        }
        return req
    }

    /** Kills the running yt-dlp process for [processId]. Partial files stay. */
    fun cancel(processId: String): Boolean = try {
        YoutubeDL.getInstance().destroyProcessById(processId)
    } catch (_: Throwable) {
        false
    }

    /**
     * The file yt-dlp printed with after_move:filepath (marker-prefixed so a
     * progress line can never be mistaken for it), otherwise the largest
     * media file left in the private work dir.
     */
    private fun findProducedFile(stdout: String, workDir: File): File? {
        val printed = stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(FILEPATH_MARKER) }
            .map { File(it.removePrefix(FILEPATH_MARKER).trim()) }
            .lastOrNull { it.isFile }
        if (printed != null) return printed
        return workDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() !in SIDE_FILE_EXT }
            ?.maxByOrNull { it.length() }
    }

    // ---- JSON parsing --------------------------------------------------

    private fun parseEntries(arr: JSONArray?): List<PlaylistEntry> {
        if (arr == null) return emptyList()
        val list = ArrayList<PlaylistEntry>()
        // The URL is the list key and the selection key: a playlist that has
        // the same video twice crashed the Home list in 1.2.0 (duplicate
        // LazyColumn key).
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            val ie = o.optString("ie_key", "")
            var url = o.optStringOrNull("url") ?: o.optStringOrNull("webpage_url") ?: ""
            if (!url.startsWith("http")) {
                url = if (ie.equals("Youtube", true) && id.isNotEmpty()) {
                    "https://www.youtube.com/watch?v=$id"
                } else {
                    url
                }
            }
            if (url.isBlank() || !seen.add(url)) continue
            val isYt = ie.startsWith("Youtube", true) || url.contains("youtube.com") || url.contains("youtu.be")
            val thumb = bestThumbnail(o)
                ?: if (isYt && id.isNotEmpty() && ie.equals("Youtube", true)) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else null
            val title = o.optStringOrNull("title")
            list += PlaylistEntry(
                url = url,
                id = id,
                // No title in flat mode (SoundCloud sets): the slug for now,
                // never the raw api-v2 URL.
                title = title ?: TitleFallback.fromUrl(url),
                titleKnown = title != null,
                durationSec = o.optDouble("duration", 0.0).let { if (it.isNaN()) 0 else it.toInt() },
                thumbnailUrl = thumb,
                uploader = o.optStringOrNull("uploader") ?: o.optStringOrNull("channel")
            )
        }
        return list
    }

    private fun bestThumbnail(o: JSONObject): String? {
        o.optStringOrNull("thumbnail")?.let { return it }
        val arr = o.optJSONArray("thumbnails") ?: return null
        var best: String? = null
        for (i in 0 until arr.length()) {
            val u = arr.optJSONObject(i)?.optStringOrNull("url") ?: continue
            best = u
        }
        return best
    }

    private fun parseInfo(o: JSONObject, originalUrl: String): VideoDetails {
        val formats = o.optJSONArray("formats")
        val heights = sortedSetOf<Int>(compareByDescending { it })
        val bestVideoSize = HashMap<Int, Long>()
        var bestAudio: Long? = null
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val vcodec = f.optString("vcodec", "none")
                val acodec = f.optString("acodec", "none")
                val size = f.optLong("filesize", 0L).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0L)
                val h = f.optInt("height", 0)
                // Storyboards ("mhtml", vcodec none) and audio are not video heights.
                if (vcodec != "none" && h > 0 && f.optString("ext") != "mhtml") {
                    heights += h
                    if (size > 0) bestVideoSize[h] = maxOf(bestVideoSize[h] ?: 0L, size)
                } else if (acodec != "none" && vcodec == "none" && size > 0) {
                    bestAudio = maxOf(bestAudio ?: 0L, size)
                }
            }
        }
        if (heights.isEmpty() && o.optInt("height", 0) > 0) heights += o.optInt("height")
        val normalized = heights.map { normalizeHeight(it) }.distinct()
        val sizes = HashMap<Int, Long>()
        for ((h, s) in bestVideoSize) {
            val n = normalizeHeight(h)
            sizes[n] = maxOf(sizes[n] ?: 0L, s + (bestAudio ?: 0L))
        }
        return VideoDetails(
            url = o.optStringOrNull("webpage_url") ?: originalUrl,
            id = o.optString("id", ""),
            title = (o.optStringOrNull("fulltitle") ?: o.optStringOrNull("title"))?.trim() ?: originalUrl,
            uploader = o.optStringOrNull("uploader") ?: o.optStringOrNull("channel"),
            durationSec = o.optDouble("duration", 0.0).let { if (it.isNaN()) 0 else it.toInt() },
            thumbnailUrl = bestThumbnail(o),
            extractor = o.optStringOrNull("extractor_key") ?: o.optStringOrNull("extractor"),
            heights = normalized,
            sizeByHeight = sizes,
            audioSize = bestAudio,
            isLive = o.optBoolean("is_live", false)
        )
    }

    /** Maps odd heights (1076, 718, 1920 portrait...) to the standard label. */
    private fun normalizeHeight(h: Int): Int {
        val std = listOf(4320, 2160, 1440, 1080, 720, 480, 360, 240, 144)
        return std.firstOrNull { h >= it * 0.92 } ?: h
    }

    companion object {
        private const val TAG = "DDL-Engine"
        private const val FILEPATH_MARKER = "DDLFILE:"
        private const val META_MARKER = "DDLMETA:"

        /** How many playlist items a [probe] reads at most (it is slower than a flat listing). */
        const val PROBE_MAX_ITEMS = 50

        /** Parses the before_dl meta line printed during a download. */
        fun parseMetaLine(line: String): DownloadMeta? {
            val t = line.trim()
            if (!t.startsWith(META_MARKER)) return null
            val parts = t.removePrefix(META_MARKER).split('\t')
            fun clean(i: Int) = parts.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() && it != "NA" }
            return DownloadMeta(clean(0), clean(1), clean(2)?.takeIf { it.startsWith("http") })
        }
        private val SIDE_FILE_EXT = setOf(
            "part", "ytdl", "temp", "tmp", "jpg", "jpeg", "png", "webp",
            "vtt", "srt", "ass", "json", "description", "lrc"
        )

        /** Turns yt-dlp stderr into one short line for the UI. */
        fun cleanError(msg: String?): String {
            if (msg.isNullOrBlank()) return "unknown_error"
            val lines = msg.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val line = lines.lastOrNull { it.contains("ERROR:") } ?: lines.lastOrNull() ?: msg
            return line.substringAfter("ERROR:").trim().take(300)
        }
    }
}

/** One item of a [YtDlpEngine.probe]: full metadata and, when it can't be downloaded, why. */
data class ProbedItem(
    val id: String,
    val url: String,
    val title: String?,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSec: Int,
    /** Raw yt-dlp text ("This video is DRM protected") or "no_formats"; null when downloadable. */
    val problem: String?
)

/** Title / artist / artwork printed by yt-dlp at the start of a download. */
data class DownloadMeta(val title: String?, val uploader: String?, val thumbnailUrl: String?)

fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "").ifBlank { null }
}
