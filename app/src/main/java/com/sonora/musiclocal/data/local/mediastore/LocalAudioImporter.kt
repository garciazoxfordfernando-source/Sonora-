package com.sonora.musiclocal.data.local.mediastore

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.AudioCategory
import com.sonora.musiclocal.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Inspects user-selected local audio URIs (SAF `OpenMultipleDocuments`) off the main thread
 * without copying files into internal storage or loading entire files into memory.
 */
object LocalAudioImporter {
  private const val IMPORTED_ID_BASE = 9_000_000_000_000L

  private val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "m4a", "ogg", "oga", "wav", "aac", "opus")
  private val SUPPORTED_MIME_PREFIXES = setOf(
    "audio/mpeg", "audio/mp3", "audio/flac", "audio/x-flac",
    "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac",
    "audio/ogg", "application/ogg", "audio/vorbis", "audio/opus",
    "audio/wav", "audio/x-wav", "audio/vnd.wave", "audio/raw",
  )

  fun stableImportedId(uriString: String): Long =
    IMPORTED_ID_BASE + (uriString.hashCode().toLong() and 0x7FFF_FFFFL)

  fun isSupportedAudio(displayName: String, mimeType: String): Boolean {
    val cleanMime = mimeType.trim().lowercase()
    val ext = displayName.substringAfterLast('.', "").trim().lowercase()
    return ext in SUPPORTED_EXTENSIONS || cleanMime in SUPPORTED_MIME_PREFIXES || cleanMime.startsWith("audio/")
  }

  suspend fun inspectAudioUri(context: Context, uri: Uri): Result<Song> = withContext(Dispatchers.IO) {
    runCatching {
      val (displayName, sizeBytes) = queryDisplayInfo(context, uri)
      val mimeType = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("").lowercase()

      if (!isSupportedAudio(displayName, mimeType)) {
        error("Formato de audio no compatible: ${displayName.ifBlank { mimeType }}")
      }

      var title = ""
      var artist = ""
      var album = ""
      var durationMs = 0L
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(context, uri)
        title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
        artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
        album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
        durationMs =
          retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      } catch (e: Exception) {
        error("No se pudieron leer metadatos de ${displayName.ifBlank { "archivo" }}")
      } finally {
        runCatching { retriever.release() }
      }

      val unknownArtist = context.getString(R.string.unknown_artist)
      val unknownAlbum = context.getString(R.string.unknown_album)
      val lowerArtist = artist.lowercase()
      val hasUnknownArtist =
        artist.isEmpty() ||
          lowerArtist == "<unknown>" ||
          lowerArtist == "unknown" ||
          lowerArtist == "unknown artist" ||
          lowerArtist == unknownArtist.lowercase()
      val resolvedTitle =
        title.ifBlank { displayName.substringBeforeLast('.').ifBlank { "Audio importado" } }
      val resolvedArtist = if (hasUnknownArtist) unknownArtist else artist
      val resolvedAlbum =
        if (album.isEmpty() || album.equals("<unknown>", ignoreCase = true)) unknownAlbum else album
      val uriStr = uri.toString()

      Song(
        id = stableImportedId(uriStr),
        title = resolvedTitle,
        artist = resolvedArtist,
        album = resolvedAlbum,
        albumId = (resolvedAlbum.hashCode().toLong() and 0x7FFF_FFFFL) + 1_000_000L,
        durationMs = durationMs.coerceAtLeast(0L),
        contentUri = uriStr,
        albumArtUri = "",
        folderPath = "imported_audio",
        folderName = "Importados",
        mimeType = mimeType.ifBlank { guessMimeFromName(displayName) },
        sizeBytes = sizeBytes.coerceAtLeast(0L),
        dateAdded = System.currentTimeMillis() / 1000L,
        trackNumber = 0,
        hasUnknownArtist = false,
        audioCategory = AudioCategory.MUSIC,
        isVideo = false,
        source = Song.SOURCE_IMPORTED_AUDIO,
      )
    }
  }

  private fun guessMimeFromName(displayName: String): String =
    when (displayName.substringAfterLast('.', "").lowercase()) {
      "mp3" -> "audio/mpeg"
      "flac" -> "audio/flac"
      "wav" -> "audio/wav"
      "m4a" -> "audio/mp4"
      "ogg", "oga" -> "audio/ogg"
      "opus" -> "audio/opus"
      "aac" -> "audio/aac"
      else -> "audio/*"
    }

  private fun queryDisplayInfo(context: Context, uri: Uri): Pair<String, Long> =
    runCatching {
      context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
            name to size.coerceAtLeast(0L)
          } else "" to 0L
        } ?: ("" to 0L)
    }.getOrDefault("" to 0L)
}
