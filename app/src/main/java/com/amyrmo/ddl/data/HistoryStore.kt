package com.amyrmo.ddl.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * One download. Since v1.1.0 the table holds every download that is not
 * dismissed — queued, paused and failed ones too — so the queue survives the
 * app being killed. The library shows only COMPLETED rows.
 */
@Entity(tableName = "downloads")
data class DownloadRecord(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val formatLabel: String,
    /** Absolute path when known (v1.0.0 rows, API <= 28, or a resolvable MediaStore path). */
    val filePath: String?,
    val fileSizeBytes: Long,
    val status: String,
    val createdAt: Long,
    val formatKey: String = "best",
    /** content:// Uri of the published file (MediaStore or SAF). Preferred over [filePath]. */
    val mediaUri: String? = null,
    val mimeType: String? = null,
    val uploader: String? = null,
    val progress: Float = 0f,
    val error: String? = null
) {
    val isAudio: Boolean
        get() = mimeType?.startsWith("audio/") == true ||
            formatKey.startsWith("audio_")

    /**
     * Plays in the built-in player. yt-dlp output always does; a file from a
     * torrent only when it is audio / video (others open with another app).
     */
    val isMedia: Boolean
        get() = mimeType?.let { it.startsWith("audio/") || it.startsWith("video/") }
            ?: (formatKey != FORMAT_KEY_TORRENT)

    companion object {
        const val FORMAT_KEY_TORRENT = "torrent"
    }
}

/**
 * One torrent that is not finished yet (1.3.0). Its .torrent and libtorrent
 * resume data live in files/torrents/<id>.torrent / <id>.resume, the data in
 * files/torrents/data/<id>/. When it finishes, the selected files are
 * published like any other download and become [DownloadRecord] rows; this
 * row is then deleted.
 */
@Entity(tableName = "torrents")
data class TorrentRecord(
    @PrimaryKey val id: String,
    val infoHash: String,
    val name: String,
    val magnet: String?,
    /** Selected libtorrent file indices, comma separated. */
    val selectedFiles: String,
    val totalBytes: Long,
    /** RUNNING / PAUSED / FAILED, or SEEDING once published. */
    val status: String,
    val progress: Float,
    val createdAt: Long,
    val error: String?
) {
    val selected: Set<Int>
        get() = selectedFiles.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
}

@Dao
interface TorrentDao {
    @Query("SELECT * FROM torrents ORDER BY createdAt ASC")
    suspend fun all(): List<TorrentRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: TorrentRecord)

    @Query("DELETE FROM torrents WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DownloadHistoryDao {
    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' ORDER BY createdAt DESC")
    fun completed(): Flow<List<DownloadRecord>>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED','RUNNING','PAUSED','FAILED') ORDER BY createdAt ASC")
    suspend fun unfinished(): List<DownloadRecord>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: String): DownloadRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DownloadRecord)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun deleteAllCompleted()
}

@Database(entities = [DownloadRecord::class, TorrentRecord::class], version = 3, exportSchema = false)
abstract class DdlDatabase : RoomDatabase() {
    abstract fun historyDao(): DownloadHistoryDao
    abstract fun torrentDao(): TorrentDao

    companion object {
        /**
         * v1 -> v2: new columns for the queue and MediaStore output. v1.0.0
         * used fallbackToDestructiveMigration, so any schema change would have
         * wiped the user's history; this keeps it. Old FAILED / CANCELLED rows
         * are dropped (they have no partial files to resume from).
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Recreate instead of ALTER TABLE ... DEFAULT so the schema
                // matches what Room generates for the entity exactly.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `downloads_new` (" +
                        "`id` TEXT NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`thumbnailUrl` TEXT, `durationSec` INTEGER NOT NULL, " +
                        "`formatLabel` TEXT NOT NULL, `filePath` TEXT, " +
                        "`fileSizeBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `formatKey` TEXT NOT NULL, " +
                        "`mediaUri` TEXT, `mimeType` TEXT, `uploader` TEXT, " +
                        "`progress` REAL NOT NULL, `error` TEXT, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "INSERT INTO downloads_new (id, url, title, thumbnailUrl, durationSec, " +
                        "formatLabel, filePath, fileSizeBytes, status, createdAt, formatKey, " +
                        "mediaUri, mimeType, uploader, progress, error) " +
                        "SELECT id, url, title, thumbnailUrl, durationSec, formatLabel, filePath, " +
                        "fileSizeBytes, status, createdAt, " +
                        "CASE WHEN formatLabel = 'MP3' THEN 'audio_mp3' " +
                        "WHEN formatLabel = 'M4A' THEN 'audio_m4a' " +
                        "WHEN formatLabel LIKE '%p' THEN REPLACE(formatLabel, 'p', '') " +
                        "ELSE 'best' END, " +
                        "NULL, NULL, NULL, 1.0, NULL FROM downloads WHERE status = 'COMPLETED'"
                )
                db.execSQL("DROP TABLE downloads")
                db.execSQL("ALTER TABLE downloads_new RENAME TO downloads")
            }
        }

        /** v2 (1.1.0 / 1.2.0) -> v3 (1.3.0): adds the torrents table; downloads is untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `torrents` (" +
                        "`id` TEXT NOT NULL, `infoHash` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`magnet` TEXT, `selectedFiles` TEXT NOT NULL, `totalBytes` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, `progress` REAL NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`error` TEXT, PRIMARY KEY(`id`))"
                )
            }
        }
    }
}
