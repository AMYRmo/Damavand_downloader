package com.amyrmo.ddl.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleFallbackTest {

    @Test
    fun soundCloudSlugAndApiId() {
        assertEquals("trigger-point", TitleFallback.fromUrl("https://soundcloud.com/farshadhiphop/trigger-point"))
        assertEquals("#2453239833", TitleFallback.fromUrl("https://api-v2.soundcloud.com/tracks/2453239833"))
        assertEquals(
            "#2453239833",
            TitleFallback.fromUrl("https://api-v2.soundcloud.com/tracks/2453239833?secret_token=s-abc")
        )
    }

    @Test
    fun otherSites() {
        assertEquals("dQw4w9WgXcQ", TitleFallback.fromUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1"))
        assertEquals("my video", TitleFallback.fromUrl("https://example.com/videos/my%20video.mp4"))
        assertEquals("example.com", TitleFallback.fromUrl("https://www.example.com/"))
    }

    @Test
    fun placeholders() {
        val url = "https://api-v2.soundcloud.com/tracks/2453239833"
        assertTrue(TitleFallback.isPlaceholder(url, url))
        assertTrue(TitleFallback.isPlaceholder("#2453239833", url))
        assertTrue(TitleFallback.isPlaceholder("", url))
        assertFalse(TitleFallback.isPlaceholder("The Gathering", url))
        assertTrue(TitleFallback.isUrlLike("https://soundcloud.co…"))
        assertFalse(TitleFallback.isUrlLike("Trigger Point"))
    }
}
