package com.sonora.musiclocal.domain.model

enum class AudioCategory {
  MUSIC,
  RINGTONE,
  ALARM,
  NOTIFICATION;

  fun displayLabel(): String =
    when (this) {
      MUSIC -> "Música"
      RINGTONE -> "Tono"
      ALARM -> "Alarma"
      NOTIFICATION -> "Notificación"
    }
}

data class Song(
  val id: Long,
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
  val audioCategory: AudioCategory = AudioCategory.MUSIC,
  val isVideo: Boolean = false,
  val source: String = SOURCE_MEDIASTORE,
) {
  val isHiddenCandidate: Boolean
    get() = !isVideo && (hasUnknownArtist || audioCategory != AudioCategory.MUSIC)

  fun hiddenReasonLabel(): String =
    when {
      isVideo -> ""
      audioCategory != AudioCategory.MUSIC && hasUnknownArtist ->
        "${audioCategory.displayLabel()} • Sin artista"
      audioCategory != AudioCategory.MUSIC -> audioCategory.displayLabel()
      hasUnknownArtist -> "Sin artista"
      else -> ""
    }

  companion object {
    const val SOURCE_MEDIASTORE = "MEDIASTORE"
    const val SOURCE_IMPORTED_AUDIO = "IMPORTED"
    const val SOURCE_MUSIC_VIDEO = "MUSIC_VIDEO"
  }
}

data class Album(
  val id: Long,
  val name: String,
  val artist: String,
  val songCount: Int,
  val artworkUri: String,
)

data class Artist(
  val name: String,
  val songCount: Int,
  val albumCount: Int,
  val artworkUri: String,
)

data class MusicFolder(
  val path: String,
  val name: String,
  val songCount: Int,
)

data class Playlist(
  val id: Long,
  val name: String,
  val createdAt: Long,
  val songCount: Int = 0,
  val coverUri: String? = null,
)

data class PlaylistWithSongs(
  val playlist: Playlist,
  val songs: List<Song>,
)
