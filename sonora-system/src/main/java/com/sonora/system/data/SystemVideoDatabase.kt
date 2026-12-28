package com.sonora.system.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "system_videos")
data class SystemVideoEntity(
  @PrimaryKey val uri: String,
  val displayName: String,
  val mimeType: String,
  val durationMs: Long,
  val sizeBytes: Long,
  val classification: String,
  val confidenceScore: Float,
  val isManualClassification: Boolean,
  val reasonSummary: String,
  val addedAtMs: Long,
)

@Dao
interface SystemVideoDao {
  @Query("SELECT * FROM system_videos ORDER BY addedAtMs DESC")
  fun observeAll(): Flow<List<SystemVideoEntity>>

  @Query("SELECT * FROM system_videos ORDER BY addedAtMs DESC")
  suspend fun getAll(): List<SystemVideoEntity>

  @Query("SELECT COUNT(*) FROM system_videos")
  suspend fun countAll(): Int

  @Query("SELECT COUNT(*) FROM system_videos WHERE classification = 'MUSIC_VIDEO'")
  suspend fun countMusicVideos(): Int

  @Query("SELECT * FROM system_videos WHERE uri = :uri LIMIT 1")
  suspend fun getByUri(uri: String): SystemVideoEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: SystemVideoEntity)

  @Query("UPDATE system_videos SET classification = :classification, isManualClassification = 1, reasonSummary = :reason WHERE uri = :uri")
  suspend fun updateManualClassification(uri: String, classification: String, reason: String)

  @Query("DELETE FROM system_videos WHERE uri = :uri")
  suspend fun deleteByUri(uri: String)
}

@Database(
  entities = [SystemVideoEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class SystemVideoDatabase : RoomDatabase() {
  abstract fun videoDao(): SystemVideoDao

  companion object {
    @Volatile private var instance: SystemVideoDatabase? = null

    fun get(context: Context): SystemVideoDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          SystemVideoDatabase::class.java,
          "sonora_system_videos.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build().also { instance = it }
      }
  }
}
