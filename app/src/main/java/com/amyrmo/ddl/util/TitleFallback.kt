package com.amyrmo.ddl.util

import java.net.URI
import java.net.URLDecoder

/**
 * A readable stand-in title for a link yt-dlp gave no title for (flat
 * playlist entries, e.g. every SoundCloud set track). 1.3.1 showed the raw
 * URL ("https://api-v2.soundcl…"); now a set track shows its slug
 * ("trigger-point") or, for an API link with only an id, "#2453239833",
 * until the real title is known.
 */
object TitleFallback {

    private val GENERIC = setOf(
        "watch", "tracks", "track", "video", "videos", "v", "p", "post", "posts", "reel", "reels",
        "status", "embed", "player", "index", "index.html", "sets", "s", "share", "media"
    )

    fun isUrlLike(title: String?): Boolean {
        if (title.isNullOrBlank()) return true
        val t = title.trim().lowercase()
        return t.startsWith("http://") || t.startsWith("https://") || t.startsWith("www.")
    }

    /** True when [title] is missing, a URL, or just our own fallback for [url]. */
    fun isPlaceholder(title: String?, url: String): Boolean =
        isUrlLike(title) || title == fromUrl(url)

    fun fromUrl(url: String): String {
        val uri = try {
            URI(url.trim())
        } catch (_: Exception) {
            null
        }
        val host = uri?.host?.removePrefix("www.").orEmpty()
        // YouTube-style ?v=ID
        uri?.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
            ?.takeIf { it.isNotBlank() }?.let { return it }
        val segments = (uri?.rawPath ?: url.substringBefore('?').substringAfter("://").substringAfter('/', ""))
            .split('/')
            .map { decode(it).trim() }
            .filter { it.isNotEmpty() }
        val last = segments.lastOrNull()
        if (last != null) {
            val clean = last.substringBeforeLast('.', last).ifBlank { last }
            if (clean.all { it.isDigit() }) {
                // ".../tracks/2453239833": an id, no slug.
                return "#$clean"
            }
            if (clean.lowercase() !in GENERIC) return clean
            segments.dropLast(1).lastOrNull { it.lowercase() !in GENERIC }?.let { return it }
        }
        return host.ifEmpty { url }
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }
}
