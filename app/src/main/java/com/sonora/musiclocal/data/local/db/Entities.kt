package com.sonora.musiclocal.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.sonora.musiclocal.domain.model.AudioCategory
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.model.VideoAccessStatus
import com.sonora.musiclocal.domain.model.VideoClassification

@Entity(tableName = "songs")
data class SongEntity(
  @PrimaryKey val id: Long,
  val title: String,
  val artist: String,
  val album: String,
  val albumId: Long,
  val durationMs: Long,
  val contentUri: String,
  val albumArtUri: String,
  val folderPath: String,
  val folderName: String,
  val mimeType: String,
  val sizeBytes: Long,
  val dateAdded: Long,
  val trackNumber: Int,
  val hasUnknownArtist: Boolean = false,
  val audioCategory: String = AudioCategory.MUSIC.name,
  val source: String = Song.SOURCE_MEDIASTORE,
) {
  fun toDomain(): Song =
    Song(
      id = id,
      title = title,
      artist = artist,
      album = album,
      albumId = albumId,
      durationMs = durationMs,
      contentUri = contentUri,
      albumArtUri = albumArtUri,
      folderPath = folderPath,
      folderName = folderName,
      mimeType = mimeType,
      sizeBytes = sizeBytes,
      dateAdded = dateAdded,
      trackNumber = trackNumber,
      hasUnknownArtist = hasUnknownArtist,
      audioCategory =
        runCatching { AudioCategory.valueOf(audioCategory) }.getOrDefault(AudioCategory.MUSIC),
      isVideo = false,
      source = source,
    )

  companion object {
    fun fromDomain(song: Song): SongEntity =
      SongEntity(
        id = song.id,
        title = song.title,
        artist = song.artist,
        album = song.album,
        albumId = song.albumId,
        durationMs = song.durationMs,
        contentUri = song.contentUri,
        albumArtUri = song.albumArtUri,
        folderPath = song.folderPath,
        folderName = song.folderName,
        mimeType = song.mimeType,
        sizeBytes = song.sizeBytes,
        dateAdded = song.dateAdded,
        trackNumber = song.trackNumber,
        hasUnknownArtist = song.hasUnknownArtist,
        audioCategory = song.audioCategory.name,
        source = song.source,
      )
  }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "playlist_songs",
  primaryKeys = ["playlistId", "songId"],
  foreignKeys = [
    ForeignKey(
      entity = PlaylistEntity::class,
      parentColumns = ["id"],
      childColumns = ["playlistId"],
      onDelete = ForeignKey.CASCADE,
    ),
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index(value = ["playlistId"]), Index(value = ["songId"])],
)
data class PlaylistSongCrossRef(
  val playlistId: Long,
  val songId: Long,
  val position: Int,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "favorite_songs",
  foreignKeys = [
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
)
data class FavoriteSongEntity(
  @PrimaryKey val songId: Long,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "allowed_hidden_songs",
  foreignKeys = [
    ForeignKey(
      entity = SongEntity::class,
      parentColumns = ["id"],
      childColumns = ["songId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
)
data class AllowedHiddenSongEntity(
  @PrimaryKey val songId: Long,
  val allowedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "excluded_songs")
data class ExcludedSongEntity(
  @PrimaryKey val songId: Long,
  val excludedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "song_audio_configs")
data class SongAudioConfigEntity(
  @PrimaryKey val songId: Long,
  val stableUri: String,
  val amplificationLevel: Int,
  val distortionEnabled: Boolean,
  val distortionIntensity: Int,
  val updatedAt: Long = System.currentTimeMillis(),
) {
  fun toDomain(): SongAudioConfig =
    SongAudioConfig(
      songId = songId,
      stableUri = stableUri,
      amplificationLevel =
        amplificationLevel.coerceIn(
          SongAudioConfig.MIN_AMPLIFICATION_LEVEL,
          SongAudioConfig.MAX_AMPLIFICATION_LEVEL,
        ),
      distortionEnabled = distortionEnabled,
      distortionIntensity =
        distortionIntensity.coerceIn(
          SongAudioConfig.MIN_DISTORTION_INTENSITY,
          SongAudioConfig.MAX_DISTORTION_INTENSITY,
        ),
      updatedAt = updatedAt,
    )

  companion object {
    fun fromDomain(config: SongAudioConfig): SongAudioConfigEntity =
      SongAudioConfigEntity(
        songId = config.songId,
        stableUri = config.stableUri,
        amplificationLevel =
          config.amplificationLevel.coerceIn(
            SongAudioConfig.MIN_AMPLIFICATION_LEVEL,
            SongAudioConfig.MAX_AMPLIFICATION_LEVEL,
          ),
        distortionEnabled = config.distortionEnabled,
        distortionIntensity =
          config.distortionIntensity.coerceIn(
            SongAudioConfig.MIN_DISTORTION_INTENSITY,
            SongAudioConfig.MAX_DISTORTION_INTENSITY,
          ),
        updatedAt = if (config.updatedAt > 0L) config.updatedAt else System.currentTimeMillis(),
      )
  }
}

@Entity(tableName = "saved_videos")
data class SavedVideoEntity(
  @PrimaryKey val uri: String,
  val displayName: String,
  val title: String,
  val artist: String,
  val album: String,
  val genre: String,
  val durationMs: Long,
  val width: Int,
  val height: Int,
  val hasAudioTrack: Boolean,
  val audioMimeType: String,
  val videoMimeType: String,
  val sampleRateHz: Int,
  val channelCount: Int,
  val canProcessAudio: Boolean,
  val classification: String,
  val classificationReason: String,
  val addedAt: Long = System.currentTimeMillis(),
  val containerMimeType: String = "",
  val fileSizeBytes: Long = 0L,
  val contentFingerprint: String = "",
  val audioTrackCount: Int = 0,
  val videoTrackCount: Int = 1,
  val isManualClassification: Boolean = false,
  val inMusicLibrary: Boolean = false,
  val inVideoLibrary: Boolean = false,
  val accessStatus: String = VideoAccessStatus.AVAILABLE.name,
  val lastAnalyzedAt: Long = 0L,
) {
  fun toDomain(): MusicVideoItem =
    MusicVideoItem(
      uri = uri,
      displayName = displayName,
      title = title,
      artist = artist,
      album = album,
      genre = genre,
      durationMs = durationMs,
      width = width,
      height = height,
      hasAudioTrack = hasAudioTrack,
      audioMimeType = audioMimeType,
      videoMimeType = videoMimeType,
      sampleRateHz = sampleRateHz,
      channelCount = channelCount,
      canProcessAudio = canProcessAudio,
      classification =
        runCatching { VideoClassification.valueOf(classification) }
          .getOrDefault(VideoClassification.PENDING_CLASSIFICATION),
      classificationReason = classificationReason,
      containerMimeType = containerMimeType,
      fileSizeBytes = fileSizeBytes,
      contentFingerprint = contentFingerprint,
      audioTrackCount = audioTrackCount,
      videoTrackCount = videoTrackCount,
      isManualClassification = isManualClassification,
      inMusicLibrary = inMusicLibrary,
      inVideoLibrary = inVideoLibrary,
      accessStatus =
        runCatching { VideoAccessStatus.valueOf(accessStatus) }
          .getOrDefault(VideoAccessStatus.AVAILABLE),
      lastAnalyzedAt = lastAnalyzedAt,
    )

  companion object {
    fun fromDomain(video: MusicVideoItem, addedAt: Long = System.currentTimeMillis()): SavedVideoEntity =
      SavedVideoEntity(
        uri = video.uri,
        displayName = video.displayName,
        title = video.title,
        artist = video.artist,
        album = video.album,
        genre = video.genre,
        durationMs = video.durationMs,
        width = video.width,
        height = video.height,
        hasAudioTrack = video.hasAudioTrack,
        audioMimeType = video.audioMimeType,
        videoMimeType = video.videoMimeType,
        sampleRateHz = video.sampleRateHz,
        channelCount = video.channelCount,
        canProcessAudio = video.canProcessAudio,
        classification = video.classification.name,
        classificationReason = video.classificationReason,
        addedAt = addedAt,
        containerMimeType = video.containerMimeType,
        fileSizeBytes = video.fileSizeBytes,
        contentFingerprint = video.contentFingerprint,
        audioTrackCount = video.audioTrackCount,
        videoTrackCount = video.videoTrackCount,
        isManualClassification = video.isManualClassification,
        inMusicLibrary = video.inMusicLibrary,
        inVideoLibrary = video.inVideoLibrary,
        accessStatus = video.accessStatus.name,
        lastAnalyzedAt = video.lastAnalyzedAt,
      )
  }
}

data class PlaylistSummaryTuple(
  val id: Long,
  val name: String,
  val createdAt: Long,
  val songCount: Int,
  val coverUri: String?,
)
