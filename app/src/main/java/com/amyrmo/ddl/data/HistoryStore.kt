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

@Database(entities = [DownloadRecord::class], version = 2, exportSchema = false)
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
    }
}
