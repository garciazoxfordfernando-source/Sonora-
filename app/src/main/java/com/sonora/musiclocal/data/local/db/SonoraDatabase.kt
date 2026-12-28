package com.sonora.musiclocal.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    SongEntity::class,
    PlaylistEntity::class,
    PlaylistSongCrossRef::class,
    FavoriteSongEntity::class,
    AllowedHiddenSongEntity::class,
    ExcludedSongEntity::class,
    SongAudioConfigEntity::class,
    SavedVideoEntity::class,
  ],
  version = 5,
  exportSchema = false,
)
abstract class SonoraDatabase : RoomDatabase() {
  abstract fun musicDao(): MusicDao

  companion object {
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE songs ADD COLUMN hasUnknownArtist INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            "ALTER TABLE songs ADD COLUMN audioCategory TEXT NOT NULL DEFAULT 'MUSIC'"
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS allowed_hidden_songs (
              songId INTEGER NOT NULL PRIMARY KEY,
              allowedAt INTEGER NOT NULL,
              FOREIGN KEY(songId) REFERENCES songs(id) ON DELETE CASCADE
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS excluded_songs (
              songId INTEGER NOT NULL PRIMARY KEY,
              excludedAt INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS song_audio_configs (
              songId INTEGER NOT NULL PRIMARY KEY,
              stableUri TEXT NOT NULL,
              amplificationLevel INTEGER NOT NULL,
              distortionEnabled INTEGER NOT NULL,
              distortionIntensity INTEGER NOT NULL,
              updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_videos (
              uri TEXT NOT NULL PRIMARY KEY,
              displayName TEXT NOT NULL,
              title TEXT NOT NULL,
              artist TEXT NOT NULL,
              album TEXT NOT NULL,
              genre TEXT NOT NULL,
              durationMs INTEGER NOT NULL,
              width INTEGER NOT NULL,
              height INTEGER NOT NULL,
              hasAudioTrack INTEGER NOT NULL,
              audioMimeType TEXT NOT NULL,
              videoMimeType TEXT NOT NULL,
              sampleRateHz INTEGER NOT NULL,
              channelCount INTEGER NOT NULL,
              canProcessAudio INTEGER NOT NULL,
              classification TEXT NOT NULL,
              classificationReason TEXT NOT NULL,
              addedAt INTEGER NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE songs ADD COLUMN source TEXT NOT NULL DEFAULT 'MEDIASTORE'")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN containerMimeType TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN contentFingerprint TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN audioTrackCount INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN videoTrackCount INTEGER NOT NULL DEFAULT 1")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN isManualClassification INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN inMusicLibrary INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN inVideoLibrary INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN accessStatus TEXT NOT NULL DEFAULT 'AVAILABLE'")
          db.execSQL("ALTER TABLE saved_videos ADD COLUMN lastAnalyzedAt INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            UPDATE saved_videos
            SET inMusicLibrary = CASE WHEN classification = 'MUSIC_VIDEO' THEN 1 ELSE 0 END,
                inVideoLibrary = CASE WHEN classification = 'MUSIC_VIDEO' THEN 1 ELSE 0 END
            """.trimIndent()
          )
        }
      }
  }
}
