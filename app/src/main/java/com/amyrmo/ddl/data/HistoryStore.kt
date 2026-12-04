package com.amyrmo.ddl.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** One finished (or failed/cancelled) download, kept for history. */
@Entity(tableName = "downloads")
data class DownloadRecord(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val formatLabel: String,
    val filePath: String?,
    val fileSizeBytes: Long,
    val status: String,
    val createdAt: Long
)

@Dao
interface DownloadHistoryDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun getAll(): Flow<List<DownloadRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DownloadRecord)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()
}

@Database(entities = [DownloadRecord::class], version = 1, exportSchema = false)
abstract class DdlDatabase : RoomDatabase() {
    abstract fun historyDao(): DownloadHistoryDao
}
