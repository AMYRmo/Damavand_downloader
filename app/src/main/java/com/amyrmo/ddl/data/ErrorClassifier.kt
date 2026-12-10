package com.amyrmo.ddl.data

/**
 * What kind of failure a yt-dlp (or app) error is. The UI shows a short,
 * translated message per kind and keeps the raw text behind "Details".
 * [retryable] false means trying again can never help (DRM, private,
 * removed, unsupported link), so no Retry button is shown.
 */
enum class ErrorKind(val retryable: Boolean) {
    DRM(false),
    PRIVATE(false),
    REMOVED(false),
    UNSUPPORTED(false),
    GEO_RESTRICTED(true),
    LOGIN_REQUIRED(true),
    RATE_LIMITED(true),
    FORBIDDEN(true),
    DNS(true),
    NETWORK_TIMEOUT(true),
    NETWORK(true),
    /** An app-internal key ("no_output_file", "torrent_failed", ...) or anything unknown. */
    OTHER(true);

    val permanent: Boolean get() = !retryable
}

/**
 * Maps yt-dlp error text to an [ErrorKind]. Pure string matching (no
 * Android), so it is unit-tested. Order matters: the most specific causes
 * first (a DRM track's text never mentions the network, a DNS failure often
 * also says "TransportError" / "Unable to download webpage").
 */
object ErrorClassifier {

    private val DRM = listOf(
        "drm protected", "drm-protected", "is drm", "drm_protected", "widevine", "playready"
    )
    private val UNSUPPORTED = listOf(
        "unsupported url", "no suitable extractor", "is not a valid url", "not a valid url",
        "invalid_url", "unsupported site"
    )
    private val PRIVATE = listOf(
        "private video", "this video is private", "this track is private", "is a private",
        "video is private", "playlist is private", "this account is private", "private account",
        "content is private"
    )
    private val REMOVED = listOf(
        "video unavailable", "has been removed", "been taken down", "no longer available",
        "does not exist", "doesn't exist", "http error 404", "404: not found", "404 not found",
        "has been terminated", "account has been suspended", "was deleted", "track was not found",
        "this video is not available", "post has been deleted", "copyright claim", "copyright grounds"
    )
    private val GEO = listOf(
        "not available in your country", "not available in your region", "geo restrict",
        "geo-restrict", "georestrict", "from your location", "blocked in your country",
        "not available from your location", "uploader has not made this video available in your country",
        "available in your country"
    )
    private val LOGIN = listOf(
        "sign in to confirm", "login required", "log in to", "login to", "requires authentication",
        "authentication required", "use --cookies", "--cookies-from-browser", "account cookies",
        "members-only", "members only", "join this channel", "confirm your age", "age-restricted",
        "age restricted", "inappropriate for some users", "http error 401", "401: unauthorized",
        "registered users", "you need to log in", "subscriber-only", "premium members"
    )
    private val RATE = listOf(
        "http error 429", "429: too many requests", "too many requests", "rate-limit",
        "rate limit", "ratelimit"
    )
    private val FORBIDDEN = listOf("http error 403", "403: forbidden", "403 forbidden")
    private val DNS = listOf(
        "no address associated with hostname", "name or service not known",
        "temporary failure in name resolution", "nodename nor servname", "getaddrinfo",
        "unable to resolve host", "errno 7]", "errno -2]", "errno -3]", "errno -5]",
        "failed to resolve", "name resolution", "nameresolutionerror"
    )
    private val TIMEOUT = listOf(
        "timed out", "timeout", "handshake", "_ssl.c", "ssl:", "sslerror", "ssl error",
        "certificate verify failed", "eof occurred in violation of protocol"
    )
    private val NETWORK = listOf(
        "network is unreachable", "connection reset", "connection refused", "connection aborted",
        "remote end closed connection", "incompleteread", "incomplete read", "transporterror",
        "connectionerror", "unable to download webpage", "unable to download json",
        "unable to download api page", "errno 101]", "errno 104]", "errno 111]", "errno 113]",
        "no route to host", "software caused connection abort", "broken pipe", "proxyerror",
        "unable to connect to proxy", "tunnel connection failed", "fetch_failed", "search_failed",
        "torrent_download_failed"
    )

    fun classify(raw: String?): ErrorKind {
        if (raw.isNullOrBlank()) return ErrorKind.OTHER
        val m = raw.lowercase()
        return when {
            DRM.any { it in m } || Regex("\\bdrm\\b").containsMatchIn(m) -> ErrorKind.DRM
            UNSUPPORTED.any { it in m } -> ErrorKind.UNSUPPORTED
            PRIVATE.any { it in m } -> ErrorKind.PRIVATE
            GEO.any { it in m } -> ErrorKind.GEO_RESTRICTED
            REMOVED.any { it in m } -> ErrorKind.REMOVED
            LOGIN.any { it in m } -> ErrorKind.LOGIN_REQUIRED
            RATE.any { it in m } -> ErrorKind.RATE_LIMITED
            FORBIDDEN.any { it in m } -> ErrorKind.FORBIDDEN
            DNS.any { it in m } -> ErrorKind.DNS
            TIMEOUT.any { it in m } -> ErrorKind.NETWORK_TIMEOUT
            NETWORK.any { it in m } -> ErrorKind.NETWORK
            else -> ErrorKind.OTHER
        }
    }

    fun isRetryable(raw: String?): Boolean = classify(raw).retryable

    /**
     * Per-item problems yt-dlp reported while probing a playlist with
     * --ignore-errors / --ignore-no-formats-error: lines such as
     * "WARNING: [soundcloud] 2453239614: This video is DRM protected" or
     * "ERROR: [youtube] abc: Private video". Returns item id → message for
     * every item with a message that classifies as a known cause.
     */
    fun itemProblems(stderr: String?): Map<String, String> {
        if (stderr.isNullOrBlank()) return emptyMap()
        val found = LinkedHashMap<String, MutableList<String>>()
        for (line in stderr.lineSequence()) {
            val match = ITEM_LINE.find(line.trim()) ?: continue
            val id = match.groupValues[2].trim()
            val msg = match.groupValues[3].trim()
            if (id.isEmpty() || msg.isEmpty()) continue
            if (classify(msg) != ErrorKind.OTHER) found.getOrPut(id) { ArrayList() } += msg
        }
        // The most telling message per item: a permanent cause (DRM, private,
        // removed) beats e.g. SoundCloud's harmless "original download format
        // is only available for registered users" warning on the same track.
        return found.mapValues { (_, msgs) ->
            msgs.minWith(compareBy<String>({ !classify(it).permanent }, { classify(it).ordinal }))
        }
    }

    private val ITEM_LINE = Regex("^(?:WARNING|ERROR):\\s*\\[([^\\]]+)\\]\\s*([^:\\s]+):\\s*(.+)$")
}
