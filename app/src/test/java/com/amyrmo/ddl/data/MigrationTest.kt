package com.amyrmo.ddl.data

import java.sql.Connection
import java.sql.DriverManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/**
 * Runs the v3 -> v4 (1.3.x -> 1.4.0) migration SQL on a real SQLite
 * database shaped like a 1.3.2 install.
 */
class MigrationTest {

    private lateinit var db: Connection

    @Before
    fun setUp() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        db.createStatement().use { st ->
            // Exactly the v3 schema (MIGRATION_1_2's downloads + MIGRATION_2_3's torrents).
            st.execute(
                "CREATE TABLE `downloads` (" +
                    "`id` TEXT NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                    "`thumbnailUrl` TEXT, `durationSec` INTEGER NOT NULL, " +
                    "`formatLabel` TEXT NOT NULL, `filePath` TEXT, " +
                    "`fileSizeBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `formatKey` TEXT NOT NULL, " +
                    "`mediaUri` TEXT, `mimeType` TEXT, `uploader` TEXT, " +
                    "`progress` REAL NOT NULL, `error` TEXT, PRIMARY KEY(`id`))"
            )
            st.execute(
                "CREATE TABLE IF NOT EXISTS `torrents` (" +
                    "`id` TEXT NOT NULL, `infoHash` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                    "`magnet` TEXT, `selectedFiles` TEXT NOT NULL, `totalBytes` INTEGER NOT NULL, " +
                    "`status` TEXT NOT NULL, `progress` REAL NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`error` TEXT, PRIMARY KEY(`id`))"
            )
            fun row(id: String, status: String, key: String) =
                st.execute(
                    "INSERT INTO downloads VALUES ('$id', 'https://x/$id', 'T $id', NULL, 10, 'L', NULL, 5, " +
                        "'$status', 1, '$key', 'content://m/$id', 'audio/mpeg', NULL, 1.0, NULL)"
                )
            row("done-video", "COMPLETED", "best")
            row("done-audio", "COMPLETED", "audio_mp3_192")
            row("paused", "PAUSED", "1080")
            row("failed", "FAILED", "best")
            row("queued", "QUEUED", "best")
            row("done-torrent", "COMPLETED", "torrent")
            row("stray-torrent", "RUNNING", "torrent")
            st.execute(
                "INSERT INTO torrents VALUES ('t1', 'abcd', 'Ubuntu', 'magnet:?xt=urn:btih:abcd', '0,1', 100, " +
                    "'RUNNING', 0.5, 1, NULL)"
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun migrate() = db.createStatement().use { st ->
        MigrationSql.V3_TO_V4.forEach { st.execute(it) }
    }

    private fun ids(): List<String> = db.createStatement().use { st ->
        st.executeQuery("SELECT id FROM downloads ORDER BY id").use { rs ->
            buildList { while (rs.next()) add(rs.getString(1)) }
        }
    }

    private fun tableExists(name: String): Boolean = db.createStatement().use { st ->
        st.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='$name'").use { it.next() }
    }

    @Test
    fun dropsTorrentsKeepsHistory() {
        migrate()
        assertFalse(tableExists("torrents"))
        assertEquals(
            listOf("done-audio", "done-torrent", "done-video", "failed", "paused", "queued"),
            ids()
        )
    }

    @Test
    fun keepsEveryColumnOfKeptRows() {
        migrate()
        db.createStatement().use { st ->
            st.executeQuery("SELECT title, formatKey, mediaUri, status FROM downloads WHERE id = 'done-audio'").use { rs ->
                rs.next()
                assertEquals("T done-audio", rs.getString(1))
                assertEquals("audio_mp3_192", rs.getString(2))
                assertEquals("content://m/done-audio", rs.getString(3))
                assertEquals("COMPLETED", rs.getString(4))
            }
        }
    }

    @Test
    fun isIdempotent() {
        migrate()
        migrate()
        assertEquals(6, ids().size)
    }

    @Test
    fun worksWithoutTorrentsTable() {
        db.createStatement().use { it.execute("DROP TABLE torrents") }
        migrate()
        assertEquals(6, ids().size)
    }
}
