package com.amyrmo.ddl.util

import java.util.Locale
import kotlin.math.floor

/** Formats seconds as H:MM:SS or M:SS. Zero or negative means unknown. */
fun formatDuration(totalSeconds: Int): String {
    if (totalSeconds <= 0) return "--:--"
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/** Formats a byte count as B / KB / MB / GB with one decimal at most. */
fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    val text = if (value >= 100 || value == floor(value)) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
    return "$text ${units[unit]}"
}

/** Formats an ETA in seconds as M:SS or H:MM:SS. Negative means unknown. */
fun formatEta(etaSeconds: Long): String {
    if (etaSeconds < 0) return ""
    // A stalled torrent can report years: show "∞" rather than an Int overflow.
    if (etaSeconds >= 100L * 3600) return "∞"
    return formatDuration(etaSeconds.toInt())
}

/** Bytes per second as "1.2 MB/s"; "0 B/s" when idle. */
fun formatSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0) "0 B/s" else formatFileSize(bytesPerSecond) + "/s"

/** Progress 0..1 as a whole-number percent string, e.g. "42%". */
fun formatPercent(progress: Float): String {
    val pct = (progress.coerceIn(0f, 1f) * 100).toInt()
    return "$pct%"
}

/**
 * Wraps Latin/number runs ("42% · 1.2MiB/s · 0:30", URLs, file names) in a
 * Unicode left-to-right isolate so they are not reordered inside a Persian
 * (RTL) sentence. v1.0.0 showed "%42" and swapped speed/ETA in Persian.
 */
fun ltr(text: String): String = "\u2066$text\u2069"

/** True when the text looks like a URL the engine can be asked about. */
fun looksLikeUrl(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return false
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return true
    // Bare domains pasted without a scheme (e.g. youtu.be/xxx).
    return Regex("""^[\w-]+(\.[\w-]+)+(/\S*)?$""").matches(trimmed)
}

/** Adds https:// when the user pasted a bare domain. */
fun normalizeUrl(text: String): String {
    val trimmed = text.trim()
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

private val urlInText = Regex("""https?://[^\s<>"'«»“”]+""")
private val magnetInText = Regex("""magnet:\?[^\s<>"'«»“”]+""", RegexOption.IGNORE_CASE)

/** True for a magnet link ("magnet:?xt=urn:btih:…"). */
fun isMagnet(text: String?): Boolean = text?.trim()?.startsWith("magnet:?", ignoreCase = true) == true

/** True for an http(s) link to a .torrent file. */
fun isTorrentUrl(text: String?): Boolean {
    val t = text?.trim() ?: return false
    if (!t.startsWith("http://") && !t.startsWith("https://")) return false
    return t.substringBefore('#').substringBefore('?').endsWith(".torrent", ignoreCase = true)
}

/**
 * Pulls the first link out of shared/copied text ("Watch this! https://..."),
 * dropping trailing punctuation that apps append (")", ".", "،", "!").
 * Returns null when the text holds no link.
 */
fun extractUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    // Magnet links (1.3.0) are offered / opened like any other link.
    magnetInText.find(text)?.let { return it.value.trimEnd('.', ',', ')', ']', '}', '!', ';', '،', '؛', '\'', '"') }
    val found = urlInText.find(text)?.value
        ?: text.trim().takeIf { looksLikeUrl(it) }
        ?: return null
    return found.trimEnd('.', ',', ')', ']', '}', '!', '?', ';', ':', '،', '؛', '\'', '"')
}

/** Parsed state of one yt-dlp / aria2c output line. */
data class ProgressUpdate(
    /** 0..1 progress of the current part, or null when the line has none. */
    val partProgress: Float? = null,
    val etaSeconds: Long? = null,
    val speed: String? = null,
    /** A new file started downloading (second part of a merge, etc). */
    val newPart: Boolean = false,
    /** ffmpeg post-processing started (merge / extract audio / embed). */
    val postProcessing: Boolean = false
)

/**
 * Parses yt-dlp progress lines ourselves instead of trusting the library's
 * callback values: those reset to 0 for the audio part of a merged download
 * (the bar jumped back from 100% to 0%), and are absent for aria2c.
 */
object ProgressParser {
    private val sideExt = setOf("vtt", "srt", "ass", "ttml", "srv1", "srv2", "srv3", "json3", "jpg", "jpeg", "png", "webp")
    private val ytPercent = Regex("""^\[download]\s+([0-9.]+)%""")
    private val ytSpeed = Regex("""at\s+(~?\s*[0-9.]+\s*[KMGT]?i?B/s)""")
    private val ytEta = Regex("""ETA\s+(?:(\d+):)?(\d+):(\d+)""")
    private val aria = Regex("""^\[#\w+\s+[^(]*\((\d+)%\)(?:.*?DL:([0-9.]+[KMGT]?i?B))?(?:.*?ETA:((?:\d+h)?(?:\d+m)?(?:\d+s)?))?""")
    private val postPrefixes = listOf(
        "[Merger]", "[ExtractAudio]", "[EmbedThumbnail]", "[EmbedSubtitle]",
        "[Metadata]", "[FixupM3u8]", "[FixupM4a]", "[FixupStretchedVideo]", "[VideoConvertor]",
        "[VideoRemuxer]", "[ThumbnailsConvertor]"
    )

    fun parse(rawLine: String?): ProgressUpdate? {
        val line = rawLine?.trim() ?: return null
        if (line.isEmpty()) return null
        if (line.startsWith("[download] Destination:")) {
            val ext = line.substringAfterLast('.', "").lowercase()
            // Subtitles / thumbnails are downloaded too; they are not a media part.
            if (ext in sideExt) return null
            return ProgressUpdate(newPart = true)
        }
        if (postPrefixes.any { line.startsWith(it) }) return ProgressUpdate(postProcessing = true)
        if (line.startsWith("[download]") && line.contains("has already been downloaded")) {
            return ProgressUpdate(partProgress = 1f)
        }
        ytPercent.find(line)?.let { m ->
            val pct = m.groupValues[1].toFloatOrNull() ?: return null
            val speed = ytSpeed.find(line)?.groupValues?.get(1)?.replace(" ", "")
                ?.takeUnless { it.startsWith("Unknown") }
            val eta = ytEta.find(line)?.let { e ->
                val h = e.groupValues[1].toLongOrNull() ?: 0L
                h * 3600 + e.groupValues[2].toLong() * 60 + e.groupValues[3].toLong()
            }
            return ProgressUpdate(partProgress = (pct / 100f).coerceIn(0f, 1f), etaSeconds = eta, speed = speed)
        }
        aria.find(line)?.let { m ->
            val pct = m.groupValues[1].toFloatOrNull() ?: return null
            val speed = m.groupValues.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let { "$it/s" }
            val eta = m.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.let { parseAriaEta(it) }
            return ProgressUpdate(partProgress = (pct / 100f).coerceIn(0f, 1f), etaSeconds = eta, speed = speed)
        }
        return null
    }

    private fun parseAriaEta(s: String): Long {
        var total = 0L
        Regex("""(\d+)([hms])""").findAll(s).forEach {
            val n = it.groupValues[1].toLong()
            total += when (it.groupValues[2]) {
                "h" -> n * 3600
                "m" -> n * 60
                else -> n
            }
        }
        return total
    }
}
