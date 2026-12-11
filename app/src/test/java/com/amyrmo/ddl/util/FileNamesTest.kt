package com.amyrmo.ddl.util

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileNamesTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("ddl-names").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun outputTemplateHasNoId() {
        assertFalse(FileNames.OUTPUT_TEMPLATE.contains("%(id)"))
        assertFalse(FileNames.OUTPUT_TEMPLATE.contains("["))
        assertEquals("%(title).120B.%(ext)s", FileNames.OUTPUT_TEMPLATE)
    }

    @Test
    fun freeNameIsKept() {
        assertEquals("Song.mp3", FileNames.unique("Song.mp3") { false })
    }

    @Test
    fun collisionsCountFromTwo() {
        val taken = setOf("Song.mp3", "Song (2).mp3")
        assertEquals("Song (3).mp3", FileNames.unique("Song.mp3") { it in taken })
        assertEquals("Song (2).mp3", FileNames.unique("Song.mp3") { it == "Song.mp3" })
    }

    @Test
    fun collisionWithoutExtensionAndDotfiles() {
        assertEquals("Song (2)", FileNames.unique("Song") { it == "Song" })
        assertEquals(".nomedia (2)", FileNames.unique(".nomedia") { it == ".nomedia" })
        assertEquals("Trailing. (2)", FileNames.unique("Trailing.") { it == "Trailing." })
    }

    @Test
    fun onlyLastExtensionIsSplit() {
        assertEquals("My.Video.Title (2).mp4", FileNames.unique("My.Video.Title.mp4") { it == "My.Video.Title.mp4" })
        assertEquals("a" to "mp3", FileNames.split("a.mp3"))
        assertEquals("a" to "", FileNames.split("a"))
    }

    @Test
    fun persianAndBracketTitles() {
        val n = "آهنگ [Official Video].mp3"
        assertEquals("آهنگ [Official Video] (2).mp3", FileNames.unique(n) { it == n })
    }

    @Test
    fun uniqueAmongIgnoresCase() {
        assertEquals("Song (2).mp3", FileNames.uniqueAmong("Song.mp3", listOf("SONG.MP3")))
        assertEquals("Song (3).mp3", FileNames.uniqueAmong("Song.mp3", listOf("song.mp3", "Song (2).MP3", "Other.mp3")))
        assertEquals("Song.mp3", FileNames.uniqueAmong("Song.mp3", emptyList()))
    }

    @Test
    fun uniqueOnRealFolder() {
        File(dir, "Song.mp3").writeText("a")
        File(dir, "Song (2).mp3").writeText("b")
        val name = FileNames.unique("Song.mp3") { File(dir, it).exists() }
        assertEquals("Song (3).mp3", name)
        // The existing files are untouched.
        assertEquals("a", File(dir, "Song.mp3").readText())
    }

    @Test
    fun stripsLegacyId() {
        assertEquals("Title.mp3", FileNames.stripLegacyId("Title [2443535229].mp3"))
        assertEquals("Title.f137.mp4.part", FileNames.stripLegacyId("Title [dQw4w9WgXcQ].f137.mp4.part"))
        assertEquals("Title.mp4.ytdl", FileNames.stripLegacyId("Title [a-b_c].mp4.ytdl"))
        assertEquals(
            "Song [Official Video].mp3",
            FileNames.stripLegacyId("Song [Official Video] [abc123].mp3")
        )
    }

    @Test
    fun leavesNewNamesAlone() {
        assertNull(FileNames.stripLegacyId("Title.mp3"))
        assertNull(FileNames.stripLegacyId("Song [Official Video].mp3"))
        assertNull(FileNames.stripLegacyId(" [abc].mp3"))
        assertNull(FileNames.stripLegacyId("Title [abc]"))
    }

    @Test
    fun migratesA132WorkFolderOnce() {
        File(dir, "Title [abc123].mp4.part").writeText("partial")
        File(dir, "Title [abc123].mp4.ytdl").writeText("state")
        FileNames.prepareWorkDir(dir)
        assertTrue(File(dir, "Title.mp4.part").isFile)
        assertTrue(File(dir, "Title.mp4.ytdl").isFile)
        assertEquals("partial", File(dir, "Title.mp4.part").readText())
        assertTrue(File(dir, FileNames.NAMING_MARKER).isFile)

        // A 1.4.0 download whose real title ends in "[2024]" is never renamed.
        File(dir, "Remix [2024].mp3.part").writeText("new")
        FileNames.prepareWorkDir(dir)
        assertTrue(File(dir, "Remix [2024].mp3.part").isFile)
        assertFalse(File(dir, "Remix.mp3.part").exists())
    }

    @Test
    fun migrationNeverOverwrites() {
        File(dir, "Title [abc].mp3.part").writeText("old")
        File(dir, "Title.mp3.part").writeText("keep")
        assertEquals(0, FileNames.migrateLegacyWorkFiles(dir))
        assertEquals("keep", File(dir, "Title.mp3.part").readText())
        assertTrue(File(dir, "Title [abc].mp3.part").isFile)
    }

    @Test
    fun freshWorkFolderIsMarked() {
        val fresh = File(dir, "new-id")
        FileNames.prepareWorkDir(fresh)
        assertTrue(fresh.isDirectory)
        assertTrue(File(fresh, FileNames.NAMING_MARKER).isFile)
    }
}
