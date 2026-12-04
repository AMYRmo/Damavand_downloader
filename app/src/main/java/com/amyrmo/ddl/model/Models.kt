package com.amyrmo.ddl.model

/** One downloadable quality choice offered to the user. */
sealed class FormatChoice {
    abstract val label: String
    abstract val ytDlpFormat: String

    /** Best video + best audio merged by yt-dlp/ffmpeg. */
    data class Best(override val label: String = "best") : FormatChoice() {
        override val ytDlpFormat: String = "bestvideo+bestaudio/best"
    }

    /** Best video at or below [height]p plus best audio. */
    data class VideoHeight(val height: Int) : FormatChoice() {
        override val label: String = "${height}p"
        override val ytDlpFormat: String =
            "bestvideo[height<=$height]+bestaudio/best[height<=$height]"
    }

    /** Audio-only extraction. */
    data class Audio(val audioFormat: String) : FormatChoice() {
        override val label: String = audioFormat.uppercase()
        override val ytDlpFormat: String = "bestaudio"
    }

    val isAudioOnly: Boolean
        get() = this is Audio
}

/** Video metadata returned by yt-dlp for a URL. */
data class VideoDetails(
    val url: String,
    val title: String,
    val uploader: String?,
    val durationSec: Int,
    val thumbnailUrl: String?,
    val extractor: String?,
    val formats: List<VideoFormatInfo>
)

/** One stream format reported by yt-dlp, reduced to what the picker needs. */
data class VideoFormatInfo(
    val formatId: String,
    val height: Int,
    val ext: String?,
    val vcodec: String?,
    val acodec: String?,
    val fileSizeApprox: Long
) {
    val hasVideo: Boolean get() = vcodec != null && vcodec != "none"
    val hasAudio: Boolean get() = acodec != null && acodec != "none"
}

enum class DownloadStatus {
    QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED
}

/** A download in progress (or paused/failed) — the live, in-memory state. */
data class ActiveDownload(
    val id: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val format: FormatChoice,
    val status: DownloadStatus,
    val progress: Float = 0f,
    val etaSeconds: Long = -1,
    val speedText: String? = null,
    val filePath: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
