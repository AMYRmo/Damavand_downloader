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
    return formatDuration(etaSeconds.toInt())
}

/** Progress 0..1 as a whole-number percent string, e.g. "42%". */
fun formatPercent(progress: Float): String {
    val pct = (progress.coerceIn(0f, 1f) * 100).toInt()
    return "$pct%"
}

/** Extracts the speed token ("1.2MiB/s") from a yt-dlp progress line, if any. */
fun parseSpeedFromLine(line: String?): String? {
    if (line.isNullOrBlank()) return null
    val match = Regex("""at\s+([0-9.]+[KMGT]?i?B/s)""").find(line)
    return match?.groupValues?.getOrNull(1)
}

/** True when the text looks like a URL the engine can be asked about. */
fun looksLikeUrl(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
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
