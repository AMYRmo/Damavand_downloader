package com.amyrmo.ddl.util

import java.io.File

/**
 * File naming for downloads (1.4.0).
 *
 * Up to 1.3.2 yt-dlp named files "Title [id].ext" ("Song [2443535229].mp3").
 * Since 1.4.0 a file is just "Title.ext". The id was what kept two
 * different videos with the same title apart, so the name is now made
 * unique where the file is published instead: "Title.ext", then
 * "Title (2).ext", "Title (3).ext"… — an existing file is never overwritten.
 *
 * Nothing in the app finds a download by its file name: the library and the
 * queue use the Room record (id, url, content Uri), so dropping the id from
 * the name changes no lookup. Files already on the phone keep their names.
 */
object FileNames {

    /**
     * yt-dlp output template, relative to a download's private work folder.
     * yt-dlp itself replaces characters that are illegal in file names;
     * ".120B" keeps long titles within file-system limits (bytes, UTF-8 safe).
     */
    const val OUTPUT_TEMPLATE = "%(title).120B.%(ext)s"

    /** Upper bound for the " (n)" counter; past it a time stamp is used. */
    private const val MAX_COUNTER = 9_999

    /**
     * [name] when [exists] says it is free, otherwise the first free
     * "base (n).ext" with n = 2, 3, … . The extension is the part after the
     * last dot (a leading dot, as in ".hidden", is not an extension).
     */
    fun unique(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val (base, ext) = split(name)
        for (n in 2..MAX_COUNTER) {
            val candidate = join("$base ($n)", ext)
            if (!exists(candidate)) return candidate
        }
        return join("$base (${System.currentTimeMillis()})", ext)
    }

    /**
     * [unique] against a list of names already in a folder, ignoring case:
     * SD cards (FAT/exFAT), SAF providers and MediaStore treat "a.mp3" and
     * "A.mp3" as the same file.
     */
    fun uniqueAmong(name: String, existing: Collection<String>): String {
        val taken = existing.mapTo(HashSet()) { it.lowercase() }
        return unique(name) { it.lowercase() in taken }
    }

    /** "Title.mp3" -> ("Title", "mp3"); "Title" -> ("Title", ""); ".nomedia" -> (".nomedia", ""). */
    fun split(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.length - 1) name to "" else name.substring(0, dot) to name.substring(dot + 1)
    }

    private fun join(base: String, ext: String) = if (ext.isEmpty()) base else "$base.$ext"

    /**
     * A 1.3.2-era partial file ("Title [abc123].f137.mp4.part") with its
     * " [id]" taken out ("Title.f137.mp4.part"); null when [name] has no
     * such id. Only the last bracket group right before the extension(s)
     * counts, so "Song [Official Video] [abc123].mp3" keeps
     * "[Official Video]".
     */
    fun stripLegacyId(name: String): String? {
        val m = LEGACY_ID.matchEntire(name) ?: return null
        val title = m.groupValues[1]
        if (title.isEmpty()) return null
        return title + m.groupValues[3]
    }

    /**
     * Renames partial / temp files that a 1.3.2 download left in its private
     * work folder to the new name scheme, so a download paused before the
     * update resumes where it stopped instead of starting over. Returns how
     * many files were renamed. A name that is already taken is left alone.
     */
    fun migrateLegacyWorkFiles(workDir: File): Int {
        val files = workDir.listFiles() ?: return 0
        var renamed = 0
        for (f in files) {
            if (!f.isFile) continue
            val newName = stripLegacyId(f.name) ?: continue
            val target = File(workDir, newName)
            if (target.exists()) continue
            if (f.renameTo(target)) renamed++
        }
        return renamed
    }

    /**
     * Marks a work folder as using the 1.4.0 names. A folder without it was
     * started by 1.3.2 (or earlier), and only such a folder is migrated: a
     * 1.4.0 title that really ends in " [2024]" must never be touched.
     * ".json" is one of the side-file extensions the engine never treats
     * as the produced media file.
     */
    const val NAMING_MARKER = ".ddl-naming-v2.json"

    /**
     * Call before yt-dlp runs in [workDir]: migrates a pre-1.4.0 folder
     * once ([migrateLegacyWorkFiles]) and marks it as 1.4.0.
     */
    fun prepareWorkDir(workDir: File) {
        workDir.mkdirs()
        val marker = File(workDir, NAMING_MARKER)
        if (marker.exists()) return
        migrateLegacyWorkFiles(workDir)
        runCatching { marker.createNewFile() }
    }

    // "<title> [<id>]<.ext>[.ext…]" — the id has no brackets / spaces and the
    // extensions no brackets, spaces or path separators.
    private val LEGACY_ID = Regex("""^(.*) \[([^\[\]\s/]+)\]((?:\.[^.\[\]\s/]+)+)$""")
}
