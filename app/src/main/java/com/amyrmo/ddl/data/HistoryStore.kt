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
     * Plays in the built-in player. yt-dlp output always does; a file kept
     * from a 1.3.x torrent only when it is audio / video (others open with
     * another app).
     */
    val isMedia: Boolean
        get() = mimeType?.let { it.startsWith("audio/") || it.startsWith("video/") }
            ?: (formatKey != LEGACY_FORMAT_KEY_TORRENT)

    companion object {
        /**
         * formatKey of library rows published by the torrent support of
         * 1.3.x. Torrents were removed in 1.4.0; these finished files stay
         * in the library like any other download.
         */
        const val LEGACY_FORMAT_KEY_TORRENT = "torrent"
    }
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

@Database(entities = [DownloadRecord::class], version = 4, exportSchema = false)
abstract class DdlDatabase : RoomDatabase() {
    abstract fun historyDao(): DownloadHistoryDao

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

        /**
         * v2 (1.1.0 / 1.2.0) -> v3 (1.3.x): added the torrents table;
         * downloads untouched. Kept so a 1.1.0 / 1.2.0 install still has a
         * path to v4 (the table is dropped again by [MIGRATION_3_4]).
         */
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

        /**
         * v3 (1.3.x) -> v4 (1.4.0): torrent support removed. Drops the
         * torrents table (unfinished torrents; their private data is deleted
         * at startup by the Application). The downloads table keeps its
         * schema and every row: finished files that came from a torrent stay
         * in the library. Only a non-finished downloads row created by a
         * torrent (none are written by 1.3.x, but be safe) is removed, so it
         * can never be restored into the queue as a yt-dlp download.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MigrationSql.V3_TO_V4.forEach { db.execSQL(it) }
            }
        }

        /** Every migration, in order (the Application and tests use this list). */
        val ALL_MIGRATIONS: Array<Migration>
            get() = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}

/**
 * SQL of [DdlDatabase.MIGRATION_3_4], kept outside the Room class so JVM
 * unit tests can run it on a real SQLite database.
 */
object MigrationSql {
    val V3_TO_V4: List<String> = listOf(
        "DROP TABLE IF EXISTS `torrents`",
        "DELETE FROM downloads WHERE formatKey = '${DownloadRecord.LEGACY_FORMAT_KEY_TORRENT}' " +
            "AND status <> 'COMPLETED'"
    )
}
