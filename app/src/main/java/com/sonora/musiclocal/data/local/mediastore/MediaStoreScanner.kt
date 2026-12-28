package com.sonora.musiclocal.data.local.mediastore

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.AudioCategory
import com.sonora.musiclocal.domain.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaStoreScanner @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  companion object {
    private val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "m4a", "ogg", "oga", "wav")
    private val SUPPORTED_MIME_PREFIXES = setOf(
      "audio/mpeg",
      "audio/mp3",
      "audio/flac",
      "audio/x-flac",
      "audio/mp4",
      "audio/m4a",
      "audio/x-m4a",
      "audio/aac",
      "audio/ogg",
      "application/ogg",
      "audio/vorbis",
      "audio/wav",
      "audio/x-wav",
      "audio/vnd.wave",
    )
    private val ALBUM_ART_BASE_URI = Uri.parse("content://media/external/audio/albumart")
  }

  suspend fun scanAudioFiles(): List<Song> = withContext(Dispatchers.IO) {
    val songs = mutableListOf<Song>()
    val collection =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
      } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
      }

    val projectionList = mutableListOf(
      MediaStore.Audio.Media._ID,
      MediaStore.Audio.Media.TITLE,
      MediaStore.Audio.Media.ARTIST,
      MediaStore.Audio.Media.ALBUM,
      MediaStore.Audio.Media.ALBUM_ID,
      MediaStore.Audio.Media.DURATION,
      MediaStore.Audio.Media.MIME_TYPE,
      MediaStore.Audio.Media.SIZE,
      MediaStore.Audio.Media.DATE_ADDED,
      MediaStore.Audio.Media.TRACK,
      MediaStore.Audio.Media.DISPLAY_NAME,
      MediaStore.Audio.Media.IS_MUSIC,
      MediaStore.Audio.Media.IS_RINGTONE,
      MediaStore.Audio.Media.IS_ALARM,
      MediaStore.Audio.Media.IS_NOTIFICATION,
      MediaStore.Audio.Media.DATA,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
    }

    val selection = "${MediaStore.Audio.Media.DURATION} > ?"
    val selectionArgs = arrayOf("1000")
    val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

    val unknownArtist = context.getString(R.string.unknown_artist)
    val unknownAlbum = context.getString(R.string.unknown_album)

    context.contentResolver.query(
      collection,
      projectionList.toTypedArray(),
      selection,
      selectionArgs,
      sortOrder,
    )?.use { cursor ->
      val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
      val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
      val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
      val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
      val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
      val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
      val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
      val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
      val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
      val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
      val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
      val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
      val isRingtoneCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
      val isAlarmCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
      val isNotificationCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
      val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
      val relativePathCol =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
          -1
        }

      while (cursor.moveToNext()) {
        val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol).orEmpty() else ""
        val mimeType = cursor.getString(mimeCol).orEmpty().lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val isMusic = if (isMusicCol >= 0) cursor.getInt(isMusicCol) != 0 else true
        val isRingtone = if (isRingtoneCol >= 0) cursor.getInt(isRingtoneCol) != 0 else false
        val isAlarm = if (isAlarmCol >= 0) cursor.getInt(isAlarmCol) != 0 else false
        val isNotification =
          if (isNotificationCol >= 0) cursor.getInt(isNotificationCol) != 0 else false

        val isSupportedFormat = ext in SUPPORTED_EXTENSIONS || mimeType in SUPPORTED_MIME_PREFIXES
        if (!isSupportedFormat && !isMusic) continue
        if (!isSupportedFormat) continue

        val id = cursor.getLong(idCol)
        val rawTitle = cursor.getString(titleCol).orEmpty().trim()
        val title = rawTitle.ifEmpty { displayName.substringBeforeLast('.').ifEmpty { "Pista $id" } }

        val rawArtist = cursor.getString(artistCol).orEmpty().trim()
        val lowerArtist = rawArtist.lowercase()
        val hasUnknownArtist =
          rawArtist.isEmpty() ||
            lowerArtist == "<unknown>" ||
            lowerArtist == "unknown" ||
            lowerArtist == "unknown artist" ||
            lowerArtist == "artista desconocido" ||
            lowerArtist == unknownArtist.lowercase()
        val artist = if (hasUnknownArtist) unknownArtist else rawArtist

        val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
        val album =
          if (rawAlbum.isEmpty() || rawAlbum.equals("<unknown>", ignoreCase = true)) {
            unknownAlbum
          } else {
            rawAlbum
          }

        val albumId = cursor.getLong(albumIdCol)
        val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
        val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
        val dateAdded = cursor.getLong(dateAddedCol)
        val trackNumber = cursor.getInt(trackCol) % 1000

        val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val albumArtUri = ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId)

        val rawDataPath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
        val relPath = if (relativePathCol >= 0) cursor.getString(relativePathCol).orEmpty() else ""
        val normalizedPath = "$rawDataPath/$relPath".lowercase().replace('\\', '/')

        val audioCategory =
          when {
            isNotification ||
              normalizedPath.contains("/notifications/") ||
              normalizedPath.startsWith("notifications/") -> AudioCategory.NOTIFICATION
            isAlarm ||
              normalizedPath.contains("/alarms/") ||
              normalizedPath.startsWith("alarms/") -> AudioCategory.ALARM
            isRingtone ||
              normalizedPath.contains("/ringtones/") ||
              normalizedPath.startsWith("ringtones/") -> AudioCategory.RINGTONE
            else -> AudioCategory.MUSIC
          }

        val (folderPath, folderName) = resolveFolder(rawDataPath, relPath)

        songs.add(
          Song(
            id = id,
            title = title,
            artist = artist,
            album = album,
            albumId = albumId,
            durationMs = durationMs,
            contentUri = contentUri.toString(),
            albumArtUri = albumArtUri.toString(),
            folderPath = folderPath,
            folderName = folderName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            dateAdded = dateAdded,
            trackNumber = trackNumber,
            hasUnknownArtist = hasUnknownArtist,
            audioCategory = audioCategory,
          )
        )
      }
    }

    songs
  }

  private fun resolveFolder(dataPath: String, relativePath: String): Pair<String, String> {
    if (dataPath.isNotBlank()) {
      val parent = File(dataPath).parent
      if (!parent.isNullOrBlank()) {
        val name = File(parent).name.ifBlank { "Almacenamiento" }
        return parent to name
      }
    }
    if (relativePath.isNotBlank()) {
      val trimmed = relativePath.trimEnd('/')
      val name = trimmed.substringAfterLast('/').ifBlank { "Almacenamiento" }
      return trimmed to name
    }
    return "root" to "Almacenamiento"
  }
}
