package com.sonora.system.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
  tableName = "system_videos",
  indices = [
    Index(value = ["classification"]),
    Index(value = ["addedAtMs"]),
  ],
)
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

@Entity(
  tableName = "audio_intelligence",
  indices = [Index(value = ["analyzedAtMs"])],
)
data class AudioIntelligenceEntity(
  @PrimaryKey val mediaUri: String,
  val estimatedGenre: String,
  val confidence: Float,
  val predominantInstruments: String,
  val energyLevel: String,
  val tempoBpm: Float,
  val intensityShifts: Int,
  val acousticPattern: String,
  val segmentSummaryJson: String,
  val smartTagsCsv: String,
  val avgBass: Float,
  val avgMid: Float,
  val avgHigh: Float,
  val avgEnergy: Float,
  val vocalRatio: Float,
  val leadingSilenceMs: Long,
  val trailingSilenceMs: Long,
  val normalizationGain: Float,
  val analyzedAtMs: Long,
)

@Entity(
  tableName = "playback_history",
  indices = [
    Index(value = ["mediaUri"]),
    Index(value = ["playedAtMs"]),
  ],
)
data class PlaybackHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val mediaUri: String,
  val title: String,
  val mediaType: String,
  val playedAtMs: Long,
  val durationPlayedMs: Long,
  val completed: Boolean,
)

@Entity(
  tableName = "media_continuity",
  indices = [Index(value = ["updatedAtMs"])],
)
data class MediaContinuityEntity(
  @PrimaryKey val mediaUri: String,
  val title: String,
  val mediaType: String,
  val positionMs: Long,
  val durationMs: Long,
  val updatedAtMs: Long,
)

@Entity(tableName = "system_preferences")
data class SystemPreferenceEntity(
  @PrimaryKey val prefKey: String,
  val prefValue: String,
  val updatedAtMs: Long,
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

  @Upsert
  suspend fun upsert(entity: SystemVideoEntity)

  @Upsert
  suspend fun upsertAll(entities: List<SystemVideoEntity>)

  @Query("UPDATE system_videos SET classification = :classification, isManualClassification = 1, reasonSummary = :reason WHERE uri = :uri")
  suspend fun updateManualClassification(uri: String, classification: String, reason: String)

  @Query("DELETE FROM system_videos WHERE uri = :uri")
  suspend fun deleteByUri(uri: String)
}

@Dao
interface MusicIntelligenceDao {
  @Query("SELECT * FROM audio_intelligence WHERE mediaUri = :mediaUri LIMIT 1")
  suspend fun getProfile(mediaUri: String): AudioIntelligenceEntity?

  @Query("SELECT COUNT(*) FROM audio_intelligence")
  suspend fun countProfiles(): Int

  @Upsert
  suspend fun upsertProfile(entity: AudioIntelligenceEntity)

  @Query("SELECT * FROM playback_history ORDER BY playedAtMs DESC LIMIT :limit")
  suspend fun getRecentHistory(limit: Int = 200): List<PlaybackHistoryEntity>

  @Query("SELECT COUNT(*) FROM playback_history")
  suspend fun countHistory(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(entry: PlaybackHistoryEntity)

  @Query("DELETE FROM playback_history WHERE playedAtMs < :cutoffMs")
  suspend fun pruneHistoryOlderThan(cutoffMs: Long)

  @Query("SELECT * FROM media_continuity WHERE mediaUri = :mediaUri LIMIT 1")
  suspend fun getContinuity(mediaUri: String): MediaContinuityEntity?

  @Query("SELECT COUNT(*) FROM media_continuity")
  suspend fun countContinuity(): Int

  @Upsert
  suspend fun upsertContinuity(entity: MediaContinuityEntity)

  @Query("DELETE FROM media_continuity WHERE mediaUri = :mediaUri")
  suspend fun deleteContinuity(mediaUri: String)

  @Query("SELECT prefValue FROM system_preferences WHERE prefKey = :key LIMIT 1")
  suspend fun getPreference(key: String): String?

  @Upsert
  suspend fun upsertPreference(entity: SystemPreferenceEntity)
}

@Database(
  entities = [
    SystemVideoEntity::class,
    AudioIntelligenceEntity::class,
    PlaybackHistoryEntity::class,
    MediaContinuityEntity::class,
    SystemPreferenceEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class SystemVideoDatabase : RoomDatabase() {
  abstract fun videoDao(): SystemVideoDao
  abstract fun intelligenceDao(): MusicIntelligenceDao

  companion object {
    const val DB_NAME = "sonora_system_videos.db"

    /**
     * Migración segura v1 -> v2: conserva íntegramente `system_videos` y añade
     * índices más las tablas locales de Music Intelligence Database.
     */
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("CREATE INDEX IF NOT EXISTS index_system_videos_classification ON system_videos(classification)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_system_videos_addedAtMs ON system_videos(addedAtMs)")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS audio_intelligence (
              mediaUri TEXT NOT NULL PRIMARY KEY,
              estimatedGenre TEXT NOT NULL,
              confidence REAL NOT NULL,
              predominantInstruments TEXT NOT NULL,
              energyLevel TEXT NOT NULL,
              tempoBpm REAL NOT NULL,
              intensityShifts INTEGER NOT NULL,
              acousticPattern TEXT NOT NULL,
              segmentSummaryJson TEXT NOT NULL,
              smartTagsCsv TEXT NOT NULL,
              avgBass REAL NOT NULL,
              avgMid REAL NOT NULL,
              avgHigh REAL NOT NULL,
              avgEnergy REAL NOT NULL,
              vocalRatio REAL NOT NULL,
              leadingSilenceMs INTEGER NOT NULL,
              trailingSilenceMs INTEGER NOT NULL,
              normalizationGain REAL NOT NULL,
              analyzedAtMs INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_audio_intelligence_analyzedAtMs ON audio_intelligence(analyzedAtMs)")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playback_history (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              mediaUri TEXT NOT NULL,
              title TEXT NOT NULL,
              mediaType TEXT NOT NULL,
              playedAtMs INTEGER NOT NULL,
              durationPlayedMs INTEGER NOT NULL,
              completed INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_mediaUri ON playback_history(mediaUri)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_playedAtMs ON playback_history(playedAtMs)")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS media_continuity (
              mediaUri TEXT NOT NULL PRIMARY KEY,
              title TEXT NOT NULL,
              mediaType TEXT NOT NULL,
              positionMs INTEGER NOT NULL,
              durationMs INTEGER NOT NULL,
              updatedAtMs INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_media_continuity_updatedAtMs ON media_continuity(updatedAtMs)")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS system_preferences (
              prefKey TEXT NOT NULL PRIMARY KEY,
              prefValue TEXT NOT NULL,
              updatedAtMs INTEGER NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    @Volatile private var instance: SystemVideoDatabase? = null

    fun get(context: Context): SystemVideoDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          SystemVideoDatabase::class.java,
          DB_NAME,
        )
          .addMigrations(MIGRATION_1_2)
          .build()
          .also { instance = it }
      }
  }
}
