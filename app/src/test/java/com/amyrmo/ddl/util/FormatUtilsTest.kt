package com.amyrmo.ddl.util

import com.amyrmo.ddl.model.FormatChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatUtilsTest {

    @Test
    fun magnetLinksAreNotLinks() {
        // Torrents were removed in 1.4.0: a magnet link is not offered as a link.
        val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Test"
        assertNull(extractUrl("Get it here: $magnet."))
        assertNull(extractUrl(magnet))
        assertFalse(looksLikeUrl(magnet))
    }

    @Test
    fun extractsHttpLink() {
        assertEquals("https://youtu.be/abc", extractUrl("Watch this! https://youtu.be/abc)"))
        assertNull(extractUrl("no link here"))
    }

    @Test
    fun etaAndSpeed() {
        assertEquals("1:05", formatEta(65))
        assertEquals("∞", formatEta(Long.MAX_VALUE / 2))
        assertEquals("", formatEta(-1))
        assertEquals("0 B/s", formatSpeed(0))
        assertEquals("1.5 MB/s", formatSpeed(1572864))
    }

    @Test
    fun formatKeysRoundTrip() {
        assertEquals(FormatChoice.Audio("mp3", 320), FormatChoice.fromKey("audio_mp3_320"))
        assertEquals(FormatChoice.Audio("m4a", 192), FormatChoice.fromKey("audio_m4a"))
        assertEquals(FormatChoice.VideoHeight(1080), FormatChoice.fromKey("1080p"))
        // Library rows kept from 1.3.x torrents still parse.
        assertTrue(FormatChoice.fromKey("torrent") is FormatChoice.Best)
    }

    @Test
    fun parsesProgressLines() {
        val u = ProgressParser.parse("[download]  42.5% of 10.00MiB at  1.20MiB/s ETA 00:07")!!
        assertEquals(0.425f, u.partProgress!!, 0.001f)
        assertEquals("1.20MiB/s", u.speed)
        assertEquals(7L, u.etaSeconds)
        assertTrue(ProgressParser.parse("[Merger] Merging formats into \"x.mp4\"")!!.postProcessing)
    }
}
