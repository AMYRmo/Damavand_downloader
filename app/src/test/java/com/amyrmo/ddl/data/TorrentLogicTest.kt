package com.amyrmo.ddl.data

import com.amyrmo.ddl.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentLogicTest {

    @Test
    fun seedingTorrentIsStoredAsSeeding() {
        assertEquals("SEEDING", TorrentLogic.recordStatus(DownloadStatus.RUNNING, seeding = true, seedingName = "SEEDING"))
        assertEquals("RUNNING", TorrentLogic.recordStatus(DownloadStatus.RUNNING, seeding = false, seedingName = "SEEDING"))
        assertEquals("PAUSED", TorrentLogic.recordStatus(DownloadStatus.PAUSED, seeding = false, seedingName = "SEEDING"))
    }

    @Test
    fun magnetLookupCopyIsNotOurs() {
        val data = "/data/user/0/com.amyrmo.ddl/files/torrents/data/abc"
        assertTrue(TorrentLogic.ownsSavePath(data, data))
        assertTrue(TorrentLogic.ownsSavePath("$data/", data))
        assertFalse(TorrentLogic.ownsSavePath("/data/user/0/com.amyrmo.ddl/files/torrents/tmp", data))
        assertTrue(TorrentLogic.ownsSavePath(null, data))
    }

    @Test
    fun libraryGetsMediaOrTheLargestFile() {
        val files = listOf(1 to ("video/mp4" to 10L), 2 to ("text/plain" to 99L), 3 to ("audio/mpeg" to 5L))
        assertEquals(listOf(1, 3), TorrentLogic.libraryPicks(files) { it }.map { it.first })
        val docs = listOf(1 to ("text/plain" to 10L), 2 to ("application/pdf" to 99L))
        assertEquals(listOf(2), TorrentLogic.libraryPicks(docs) { it }.map { it.first })
        assertTrue(TorrentLogic.libraryPicks(emptyList<Pair<Int, Pair<String, Long>>>()) { it }.isEmpty())
    }

    @Test
    fun redirectsAreResolvedAndLimitedToHttp() {
        assertEquals(
            "https://example.com/a.torrent",
            TorrentLogic.redirectTarget("http://example.com/a.torrent", "https://example.com/a.torrent")
        )
        assertEquals(
            "https://example.com/dl/b.torrent",
            TorrentLogic.redirectTarget("https://example.com/x/y", "/dl/b.torrent")
        )
        assertNull(TorrentLogic.redirectTarget("https://example.com/", "file:///etc/hosts"))
        assertNull(TorrentLogic.redirectTarget("https://example.com/", null))
    }
}
