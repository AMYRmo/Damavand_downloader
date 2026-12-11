package com.amyrmo.ddl.model

/** One downloadable quality choice offered to the user. */
sealed class FormatChoice {
    abstract val label: String
    abstract val ytDlpFormat: String

    /** Stable key used to persist the choice (settings + queued downloads). */
    abstract val key: String

    /** Best video + best audio merged by yt-dlp/ffmpeg, falling back to the best single file. */
    data class Best(override val label: String = "best") : FormatChoice() {
        override val ytDlpFormat: String = "bv*+ba/b"
        override val key: String = "best"
    }

    /**
     * Best video at or below [height]p plus best audio. The trailing
     * fallbacks keep the request valid when a site has no stream at or below
     * that height (v1.0.0 failed with "Requested format is not available")
     * or only serves pre-merged files.
     */
    data class VideoHeight(val height: Int) : FormatChoice() {
        override val label: String = "${height}p"
        override val ytDlpFormat: String =
            "bv*[height<=$height]+ba/b[height<=$height]/bv*+ba/b"
        override val key: String = height.toString()
    }

    /**
     * Audio-only extraction (needs ffmpeg, which is bundled) at [bitrate]
     * kbit/s (128 / 192 / 256 / 320).
     */
    data class Audio(val audioFormat: String, val bitrate: Int = DEFAULT_BITRATE) : FormatChoice() {
        override val label: String = "${audioFormat.uppercase()} ${bitrate}k"

        // "bestaudio" alone failed on sites that only serve muxed files
        // (many TikTok/Instagram posts): fall back to the best file and let
        // ffmpeg extract the audio from it.
        override val ytDlpFormat: String =
            if (audioFormat == "m4a") "ba[ext=m4a]/ba/b" else "ba/b"
        override val key: String = "audio_${audioFormat}_$bitrate"
    }

    val isAudioOnly: Boolean
        get() = this is Audio

    companion object {
        const val DEFAULT_BITRATE = 192

        /** Parses a stored key (or a v1.0.0 label such as "1080p" / "MP3"). */
        fun fromKey(key: String?): FormatChoice {
            val k = key?.trim().orEmpty()
            return when {
                k.isEmpty() || k.equals("best", true) -> Best()
                k.startsWith("audio_") -> {
                    // "audio_mp3_192" (1.2.0+) or "audio_mp3" (1.1.0).
                    val parts = k.removePrefix("audio_").split('_')
                    val fmt = parts.getOrNull(0)?.lowercase()?.takeIf { it == "mp3" || it == "m4a" } ?: "mp3"
                    val br = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 64..512 } ?: DEFAULT_BITRATE
                    Audio(fmt, br)
                }
                k.equals("mp3", true) || k.equals("m4a", true) -> Audio(k.lowercase())
                k.removeSuffix("p").toIntOrNull() != null -> VideoHeight(k.removeSuffix("p").toInt())
                else -> Best()
            }
        }
    }
}

/** Video metadata returned by yt-dlp for a single URL. */
data class VideoDetails(
    val url: String,
    val id: String,
    val title: String,
    val uploader: String?,
    val durationSec: Int,
    val thumbnailUrl: String?,
    val extractor: String?,
    /** Available video heights (normalised to 2160/1440/1080/...), highest first. */
    val heights: List<Int>,
    /** Approximate size (video + best audio) per normalised height, when known. */
    val sizeByHeight: Map<Int, Long>,
    val audioSize: Long?,
    val isLive: Boolean
) {
    val hasVideo: Boolean get() = heights.isNotEmpty()
}

/** One entry of a playlist, channel or search result (flat extraction). */
data class PlaylistEntry(
    val url: String,
    val id: String,
    val title: String,
    val durationSec: Int,
    val thumbnailUrl: String?,
    val uploader: String?,
    /** False while [title] is only a stand-in from the URL (1.3.2). */
    val titleKnown: Boolean = true,
    /**
     * Set when a probe found this item can't be downloaded (raw yt-dlp text,
     * e.g. "This video is DRM protected"); it is then not selectable.
     */
    val problem: String? = null
)

/** One file inside a torrent. [index] is libtorrent's file index. */
data class TorrentFileEntry(val index: Int, val path: String, val size: Long)

/** Metadata of a magnet link / .torrent file, shown before the download starts. */
class TorrentMeta(
    val name: String,
    /** v1 info-hash, lower-case hex. */
    val infoHash: String,
    val totalSize: Long,
    val files: List<TorrentFileEntry>,
    /** The bencoded .torrent (from the file, or fetched from peers for a magnet). */
    val torrentBytes: ByteArray,
    val magnet: String?
)

/** What a URL resolved to. */
sealed interface FetchResult {
    data class Single(val details: VideoDetails) : FetchResult
    data class Playlist(
        val url: String,
        val title: String,
        val uploader: String?,
        val entries: List<PlaylistEntry>
    ) : FetchResult
    data class Torrent(val meta: TorrentMeta) : FetchResult
}

/** What a running torrent is doing (shown in the queue and notification). */
enum class TorrentPhase {
    METADATA, CHECKING, DOWNLOADING, SEEDING, WAITING_WIFI, FINISHING
}

enum class DownloadStatus {
    QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED
}

/** A download in progress (or queued/paused/failed): the live state. */
data class ActiveDownload(
    val id: String,
    val url: String,
    val title: String,
    val uploader: String? = null,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val format: FormatChoice,
    val status: DownloadStatus,
    val progress: Float = 0f,
    val etaSeconds: Long = -1,
    val speedText: String? = null,
    /** Which part is downloading (video then audio when merging). */
    val partIndex: Int = 0,
    /** yt-dlp is merging / extracting audio / embedding (no byte progress). */
    val postProcessing: Boolean = false,
    val filePath: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    // ---- torrents (1.3.0) ----
    val isTorrent: Boolean = false,
    val infoHash: String? = null,
    val uploadSpeedText: String? = null,
    val peers: Int = 0,
    val seeds: Int = 0,
    /** Wanted bytes (selected files) and how many of them are done. */
    val totalBytes: Long = 0L,
    val doneBytes: Long = 0L,
    val torrentPhase: TorrentPhase? = null,
    /** Finished and published, still uploading (Settings → seed after download). */
    val seeding: Boolean = false,
    /**
     * Items queued together from one playlist / album share this id (1.3.2),
     * so a batch where every item failed for the same permanent reason is
     * shown as one notice. In memory only.
     */
    val batchId: String? = null
)
