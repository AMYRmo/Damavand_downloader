package com.amyrmo.ddl.data

import com.amyrmo.ddl.model.DownloadStatus
import java.net.URL

/** Pure torrent decisions of [TorrentManager], kept free of Android and libtorrent for unit tests. */
internal object TorrentLogic {

    /**
     * Status written to the torrents table. A seeding torrent is RUNNING in
     * the queue but must be stored as SEEDING: 1.3.0 overwrote SEEDING with
     * RUNNING on the next periodic save, so after an app restart the
     * finished torrent came back paused and was published a second time.
     */
    fun recordStatus(status: DownloadStatus, seeding: Boolean, seedingName: String): String =
        if (seeding) seedingName else status.name

    /**
     * True when a libtorrent handle saving into [savePath] is ours for the
     * data folder [expected]. A magnet lookup adds a temporary torrent with
     * the same info-hash in another folder; its alerts must be ignored.
     * Unknown (null) counts as ours so real errors are never dropped.
     */
    fun ownsSavePath(savePath: String?, expected: String): Boolean {
        if (savePath.isNullOrBlank()) return true
        return savePath.trimEnd('/', '\\') == expected.trimEnd('/', '\\')
    }

    /**
     * Which published files get a Library row: every audio / video file, or
     * the largest file when the torrent has no media at all.
     */
    fun <K, P> libraryPicks(published: List<Pair<K, P>>, info: (P) -> Pair<String, Long>): List<Pair<K, P>> {
        if (published.isEmpty()) return emptyList()
        val media = published.filter { (_, p) ->
            val mime = info(p).first
            mime.startsWith("audio/") || mime.startsWith("video/")
        }
        return media.ifEmpty { listOf(published.maxBy { info(it.second).second }) }
    }

    /** Absolute http(s) target of a redirect [location] from [current]; null if unusable. */
    fun redirectTarget(current: String, location: String?): String? {
        if (location.isNullOrBlank()) return null
        val next = runCatching { URL(URL(current), location.trim()) }.getOrNull() ?: return null
        val scheme = next.protocol?.lowercase()
        return if (scheme == "http" || scheme == "https") next.toString() else null
    }
}
