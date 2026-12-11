package com.amyrmo.ddl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real yt-dlp error lines (as left by YtDlpEngine.cleanError or raw stderr). */
class ErrorClassifierTest {

    private fun kind(s: String?) = ErrorClassifier.classify(s)

    @Test
    fun drm() {
        assertEquals(ErrorKind.DRM, kind("[soundcloud] 2453239614: This video is DRM protected"))
        assertEquals(ErrorKind.DRM, kind("ERROR: [soundcloud] 2453239833: This video is DRM protected"))
        assertEquals(ErrorKind.DRM, kind("[Disney] abc: This video is DRM-protected"))
        assertEquals(ErrorKind.DRM, kind("The requested site is known to use DRM protection. It will NOT be supported."))
        assertFalse(ErrorKind.DRM.retryable)
    }

    @Test
    fun drmWinsOverNetworkWords() {
        // A DRM line is permanent even when the text also names a webpage.
        assertEquals(ErrorKind.DRM, kind("Unable to download webpage: This video is DRM protected"))
    }

    @Test
    fun networkTimeoutAndSsl() {
        assertEquals(
            ErrorKind.NETWORK_TIMEOUT,
            kind("[soundcloud:set] Unable to download webpage: _ssl.c:993: The handshake operation timed out")
        )
        assertEquals(ErrorKind.NETWORK_TIMEOUT, kind("Unable to download webpage: The read operation timed out"))
        assertEquals(
            ErrorKind.NETWORK_TIMEOUT,
            kind("Unable to download webpage: [SSL: CERTIFICATE_VERIFY_FAILED] certificate verify failed")
        )
        assertTrue(ErrorKind.NETWORK_TIMEOUT.retryable)
    }

    @Test
    fun dns() {
        assertEquals(
            ErrorKind.DNS,
            kind("[Errno 7] No address associated with hostname (caused by TransportError(\"[Errno 7] No address associated with hostname\"))")
        )
        assertEquals(ErrorKind.DNS, kind("<urlopen error [Errno -2] Name or service not known>"))
        assertEquals(ErrorKind.DNS, kind("Unable to download webpage: [Errno -3] Temporary failure in name resolution"))
        assertEquals(ErrorKind.DNS, kind("getaddrinfo failed"))
        assertTrue(ErrorKind.DNS.retryable)
    }

    @Test
    fun genericNetwork() {
        assertEquals(ErrorKind.NETWORK, kind("[Errno 101] Network is unreachable"))
        assertEquals(ErrorKind.NETWORK, kind("Connection reset by peer (caused by TransportError)"))
        assertEquals(ErrorKind.NETWORK, kind("Remote end closed connection without response"))
    }

    @Test
    fun geo() {
        assertEquals(
            ErrorKind.GEO_RESTRICTED,
            kind("[youtube] abc: The uploader has not made this video available in your country")
        )
        assertEquals(ErrorKind.GEO_RESTRICTED, kind("This video is not available from your location due to geo restriction"))
        assertTrue(ErrorKind.GEO_RESTRICTED.retryable)
    }

    @Test
    fun privateAndRemoved() {
        assertEquals(
            ErrorKind.PRIVATE,
            kind("[youtube] abc: Private video. Sign in if you've been granted access to this video. Use --cookies-from-browser or --cookies")
        )
        assertEquals(ErrorKind.PRIVATE, kind("[instagram] xyz: This account is private"))
        assertEquals(ErrorKind.REMOVED, kind("[youtube] abc: Video unavailable. This video has been removed by the uploader"))
        assertEquals(ErrorKind.REMOVED, kind("Unable to download JSON metadata: HTTP Error 404: Not Found"))
        assertFalse(ErrorKind.PRIVATE.retryable)
        assertFalse(ErrorKind.REMOVED.retryable)
    }

    @Test
    fun login() {
        assertEquals(
            ErrorKind.LOGIN_REQUIRED,
            kind("[youtube] abc: Sign in to confirm you're not a bot. Use --cookies-from-browser or --cookies for the authentication.")
        )
        assertEquals(ErrorKind.LOGIN_REQUIRED, kind("[youtube] abc: Sign in to confirm your age. This video may be inappropriate for some users."))
        assertEquals(ErrorKind.LOGIN_REQUIRED, kind("[instagram] xyz: Requested content is not available, rate-limit reached or login required"))
        assertTrue(ErrorKind.LOGIN_REQUIRED.retryable)
    }

    @Test
    fun unsupported() {
        assertEquals(ErrorKind.UNSUPPORTED, kind("Unsupported URL: https://example.com/page"))
        assertEquals(ErrorKind.UNSUPPORTED, kind("'notaurl' is not a valid URL"))
        assertFalse(ErrorKind.UNSUPPORTED.retryable)
    }

    @Test
    fun http403And429() {
        assertEquals(ErrorKind.FORBIDDEN, kind("unable to download video data: HTTP Error 403: Forbidden"))
        assertEquals(ErrorKind.RATE_LIMITED, kind("Unable to download webpage: HTTP Error 429: Too Many Requests"))
        assertTrue(ErrorKind.FORBIDDEN.retryable)
        assertTrue(ErrorKind.RATE_LIMITED.retryable)
    }

    @Test
    fun unknownAndInternal() {
        assertEquals(ErrorKind.OTHER, kind(null))
        assertEquals(ErrorKind.OTHER, kind(""))
        assertEquals(ErrorKind.OTHER, kind("no_output_file"))
        assertEquals(ErrorKind.OTHER, kind("Requested format is not available"))
        assertTrue(ErrorClassifier.isRetryable("something odd happened"))
        // "drm" inside another word is not DRM.
        assertEquals(ErrorKind.OTHER, kind("[generic] drmusic: weird failure"))
    }

    @Test
    fun itemProblemsFromProbeStderr() {
        val stderr = """
            WARNING: Original download format is only available for registered users. Use --username and --password
            WARNING: [soundcloud] 2453239614: Original download format is only available for registered users.
            WARNING: [soundcloud] 2453239614: This video is DRM protected
            WARNING: No video formats found!
            WARNING: Requested format is not available
            WARNING: [soundcloud] 2453238399: This video is DRM protected
            WARNING: [soundcloud] 111: 'abr_sq' format not found
            ERROR: [youtube] dQw4w9WgXcQ: Private video. Sign in if you've been granted access
        """.trimIndent()
        val problems = ErrorClassifier.itemProblems(stderr)
        assertEquals(3, problems.size)
        // The DRM line wins over the harmless "registered users" warning.
        assertEquals(ErrorKind.DRM, kind(problems["2453239614"]))
        assertEquals(ErrorKind.DRM, kind(problems["2453238399"]))
        assertEquals(ErrorKind.PRIVATE, kind(problems["dQw4w9WgXcQ"]))
        assertFalse(problems.containsKey("111"))
        assertTrue(ErrorClassifier.itemProblems(null).isEmpty())
    }

    @Test
    fun magnetLinksAreAPermanentUnsupportedError() {
        // 1.4.0 removed torrents: no Retry button for a pasted magnet link.
        assertEquals(ErrorKind.UNSUPPORTED, ErrorClassifier.classify("magnet_unsupported"))
        assertFalse(ErrorClassifier.isRetryable("magnet_unsupported"))
    }
}
