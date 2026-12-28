package com.sonora.musiclocal.player.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.VideoAccessStatus
import com.sonora.musiclocal.domain.model.VideoClassification
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Strictly local, deterministic two-phase classifier for local video files:
 *
 * - **Phase 1 (Technical)**: Extracts container MIME, file size, duration, resolution, audio/video
 *   track counts, codecs, sample rate, channel count, and available metadata via native Android
 *   APIs (`ContentResolver`, `MediaMetadataRetriever`, `MediaExtractor`) off the main thread.
 * - **Phase 2 (Musical)**: Combines metadata, descriptive cues, duration plausibility, and
 *   anti-false-positive rules (never classifying by extension, codec, duration, or audio presence
 *   alone). Ambiguous items become [VideoClassification.PENDING_CLASSIFICATION] for manual review.
 *
 * Zero Internet access or remote uploads.
 */
object MusicVideoClassifier {
  private val SUPPORTED_AUDIO_MIMES =
    setOf(
      "audio/mp4a-latm",
      "audio/mpeg",
      "audio/flac",
      "audio/x-flac",
      "audio/vorbis",
      "audio/opus",
      "audio/raw",
      "audio/wav",
      "audio/x-wav",
      "audio/aac",
    )

  private val SUPPORTED_VIDEO_MIMES =
    setOf(
      "video/avc",
      "video/hevc",
      "video/mp4v-es",
      "video/x-vnd.on2.vp8",
      "video/x-vnd.on2.vp9",
      "video/av01",
      "video/mp4",
      "video/x-matroska",
      "video/quicktime",
      "video/webm",
      "video/3gpp",
    )

  private val MUSIC_GENRE_HINTS =
    setOf(
      "music", "pop", "rock", "hip hop", "hip-hop", "rap", "electronic", "edm",
      "reggaeton", "latin", "salsa", "bachata", "cumbia", "jazz", "blues", "r&b",
      "soul", "funk", "metal", "punk", "indie", "folk", "country", "classical",
      "trap", "house", "techno", "dance", "disco", "ambient", "soundtrack", "k-pop",
      "synthwave", "lo-fi", "lofi", "musica", "música", "balada",
    )

  private val MUSIC_TEXT_KEYWORDS =
    listOf(
      "official video", "official music video", "music video", "video oficial",
      "videoclip", "lyric video", "lyrics", "letra", "live session", "en vivo",
      "concert", "concierto", "acoustic", "acústico", "remaster", "remix",
      "feat.", "ft.", "karaoke", "visualizer", "audio oficial", "official audio",
      "music", "mv", "vevo", "records", "session", "cover", "unplugged",
      "single", "album", "álbum", "soundtrack", "ost",
    )

  private val NON_MUSICAL_KEYWORDS =
    listOf(
      "película", "pelicula", "movie", "full movie", "film", "trailer", "tráiler",
      "documental", "documentary", "podcast", "vlog", "tutorial", "entrevista",
      "interview", "gameplay", "walkthrough", "clase", "webinar", "noticias",
      "news", "reunión", "reunion", "meeting", "grabación", "grabacion",
      "recording", "cumpleaños", "vacaciones", "vacation", "boda", "wedding",
    )

  private val CAMERA_NOISE_PREFIXES =
    listOf(
      "vid_", "pxl_", "img_", "dji_", "screen_record", "screenrecord",
      "whatsapp video", "dcim_", "mov_",
    )

  data class RawVideoMetadata(
    val uri: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val author: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudioTrack: Boolean,
    val hasVideoTrack: Boolean,
    val audioMimeType: String,
    val videoMimeType: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val musicRecognitionEnabled: Boolean = true,
    val containerMimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val audioTrackCount: Int = if (hasAudioTrack) 1 else 0,
    val videoTrackCount: Int = if (hasVideoTrack) 1 else 0,
    val manualConfirmEnabled: Boolean = true,
  )

  fun buildFingerprint(displayName: String, durationMs: Long, fileSizeBytes: Long): String {
    val cleanName = displayName.trim().lowercase()
    return "$cleanName|$durationMs|$fileSizeBytes"
  }

  /**
   * Pure classification logic usable directly in JVM unit tests and runtime inspection.
   * Never marks a file as [VideoClassification.MUSIC_VIDEO] solely because of format/extension,
   * codec, duration, or audio track presence.
   */
  fun classifyMetadata(meta: RawVideoMetadata): MusicVideoItem {
    val audioMime = meta.audioMimeType.trim().lowercase()
    val videoMime = meta.videoMimeType.trim().lowercase()
    val containerMime = meta.containerMimeType.trim().lowercase()
    val canProcessAudio =
      meta.hasAudioTrack &&
        meta.sampleRateHz in 8_000..192_000 &&
        meta.channelCount in 1..8 &&
        (audioMime.isEmpty() || audioMime in SUPPORTED_AUDIO_MIMES || audioMime.startsWith("audio/"))

    val hasPlayableVideo =
      meta.hasVideoTrack &&
        (videoMime.isEmpty() || videoMime in SUPPORTED_VIDEO_MIMES || videoMime.startsWith("video/"))

    val cleanTitle = meta.title.trim()
    val cleanArtist = meta.artist.trim().takeUnless { it.equals("<unknown>", ignoreCase = true) }.orEmpty()
    val cleanAlbum = meta.album.trim().takeUnless { it.equals("<unknown>", ignoreCase = true) }.orEmpty()
    val cleanGenre = meta.genre.trim()
    val cleanAuthor = meta.author.trim()
    val lowerName = meta.displayName.trim().lowercase()
    val combinedText = "$cleanTitle $cleanArtist $cleanAlbum $cleanAuthor $lowerName".lowercase()

    val isGenericCameraClip =
      CAMERA_NOISE_PREFIXES.any { lowerName.startsWith(it) } &&
        cleanArtist.isEmpty() &&
        cleanAlbum.isEmpty() &&
        cleanGenre.isEmpty()

    val matchedNonMusical = NON_MUSICAL_KEYWORDS.firstOrNull { kw -> containsTokenOrPhrase(combinedText, kw) }
    val hasExplicitGenre =
      cleanGenre.isNotEmpty() && MUSIC_GENRE_HINTS.any { cleanGenre.lowercase().contains(it) }
    val hasExplicitArtist = cleanArtist.isNotEmpty()
    val hasExplicitAlbum = cleanAlbum.isNotEmpty()
    val matchedMusicKeyword = MUSIC_TEXT_KEYWORDS.firstOrNull { kw -> containsTokenOrPhrase(combinedText, kw) }

    var musicalSignals = 0
    val reasons = mutableListOf<String>()

    if (hasExplicitGenre) {
      musicalSignals += 2
      reasons.add("género musical ($cleanGenre)")
    }
    if (hasExplicitArtist) {
      musicalSignals += 2
      reasons.add("artista en metadatos")
    }
    if (hasExplicitAlbum) {
      musicalSignals += 1
      reasons.add("álbum en metadatos")
    }
    if (matchedMusicKeyword != null) {
      musicalSignals += 2
      reasons.add("etiqueta musical («$matchedMusicKeyword»)")
    }

    val durationPlausible = meta.durationMs in 20_000L..900_000L // 20s .. 15min
    val isMovieLength = meta.durationMs > 1_800_000L // > 30min

    val (classification, summaryReason) =
      when {
        !meta.hasAudioTrack ->
          VideoClassification.NO_AUDIO_VIDEO to "Sin pista de audio (no musical)"

        !hasPlayableVideo ->
          VideoClassification.NORMAL_VIDEO to "Formato de vídeo no compatible"

        !canProcessAudio ->
          VideoClassification.NORMAL_VIDEO to "Audio no procesable para visualización"

        !meta.musicRecognitionEnabled ->
          VideoClassification.NORMAL_VIDEO to "Reconocimiento musical desactivado"

        isGenericCameraClip ->
          VideoClassification.NORMAL_VIDEO to "Grabación personal sin evidencia musical"

        (matchedNonMusical != null && !(hasExplicitArtist && hasExplicitGenre)) ->
          VideoClassification.NORMAL_VIDEO to
            "Contenido no musical detectado («$matchedNonMusical»)"

        isMovieLength && !(hasExplicitArtist && hasExplicitGenre) ->
          VideoClassification.NORMAL_VIDEO to
            "Duración extensa compatible con película o programa, no videoclip"

        musicalSignals >= 2 && durationPlausible ->
          VideoClassification.MUSIC_VIDEO to
            "Reconocido como vídeo musical: ${reasons.joinToString(", ")}"

        musicalSignals == 1 || (cleanTitle.isNotEmpty() && durationPlausible) ->
          if (meta.manualConfirmEnabled) {
            VideoClassification.PENDING_CLASSIFICATION to
              "Evidencia insuficiente; confirma manualmente si es un vídeo musical"
          } else {
            VideoClassification.NORMAL_VIDEO to
              "Metadatos insuficientes para clasificarlo como vídeo musical"
          }

        else ->
          if (meta.manualConfirmEnabled) {
            VideoClassification.PENDING_CLASSIFICATION to
              "Contiene audio, pero sin datos suficientes para clasificarlo automáticamente"
          } else {
            VideoClassification.NORMAL_VIDEO to
              "Contiene audio, pero sin metadatos suficientes para clasificarlo como música"
          }
      }

    val resolvedTitle =
      cleanTitle.ifEmpty {
        meta.displayName.substringBeforeLast('.').ifEmpty { "Vídeo local" }
      }
    val fingerprint = buildFingerprint(meta.displayName.ifBlank { resolvedTitle }, meta.durationMs, meta.fileSizeBytes)
    val inMusic = classification == VideoClassification.MUSIC_VIDEO

    return MusicVideoItem(
      uri = meta.uri,
      displayName = meta.displayName,
      title = resolvedTitle,
      artist = cleanArtist.ifEmpty { "Vídeo local" },
      album = cleanAlbum,
      genre = cleanGenre,
      durationMs = meta.durationMs.coerceAtLeast(0L),
      width = meta.width.coerceAtLeast(0),
      height = meta.height.coerceAtLeast(0),
      hasAudioTrack = meta.hasAudioTrack,
      audioMimeType = audioMime,
      videoMimeType = videoMime,
      sampleRateHz = meta.sampleRateHz.coerceAtLeast(0),
      channelCount = meta.channelCount.coerceAtLeast(0),
      canProcessAudio = canProcessAudio,
      classification = classification,
      classificationReason = summaryReason,
      containerMimeType = containerMime,
      fileSizeBytes = meta.fileSizeBytes.coerceAtLeast(0L),
      contentFingerprint = fingerprint,
      audioTrackCount = meta.audioTrackCount.coerceAtLeast(if (meta.hasAudioTrack) 1 else 0),
      videoTrackCount = meta.videoTrackCount.coerceAtLeast(if (meta.hasVideoTrack) 1 else 0),
      isManualClassification = false,
      inMusicLibrary = inMusic,
      inVideoLibrary = inMusic,
      accessStatus = VideoAccessStatus.AVAILABLE,
      lastAnalyzedAt = System.currentTimeMillis(),
    )
  }

  /**
   * Produces a manually confirmed or corrected classification while keeping the original file URI
   * untouched. Can be called repeatedly whenever the user corrects a previous decision.
   */
  fun applyManualClassification(
    item: MusicVideoItem,
    target: VideoClassification,
  ): MusicVideoItem {
    val reason =
      when (target) {
        VideoClassification.MUSIC_VIDEO -> "Confirmado manualmente como vídeo musical"
        VideoClassification.NORMAL_VIDEO -> "Confirmado manualmente como vídeo no musical"
        VideoClassification.PENDING_CLASSIFICATION -> "Marcado manualmente como pendiente de clasificación"
        VideoClassification.NO_AUDIO_VIDEO -> "Sin pista de audio (no musical)"
      }
    val includeInMusicLibs = target == VideoClassification.MUSIC_VIDEO
    return item.copy(
      classification = target,
      classificationReason = reason,
      isManualClassification = true,
      inMusicLibrary = includeInMusicLibs,
      inVideoLibrary = includeInMusicLibs,
    )
  }

  /**
   * Checks whether a persisted `content://` URI is still readable without loading the file.
   */
  suspend fun checkUriAccessStatus(context: Context, uriString: String): VideoAccessStatus =
    withContext(Dispatchers.IO) {
      val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext VideoAccessStatus.ERROR
      try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
          return@withContext VideoAccessStatus.AVAILABLE
        }
        VideoAccessStatus.MISSING
      } catch (_: SecurityException) {
        VideoAccessStatus.PERMISSION_REVOKED
      } catch (_: FileNotFoundException) {
        VideoAccessStatus.MISSING
      } catch (_: IllegalArgumentException) {
        VideoAccessStatus.ERROR
      } catch (_: Exception) {
        VideoAccessStatus.ERROR
      }
    }

  /**
   * Inspects a local video `content://` URI off the main thread using native Android APIs only.
   */
  suspend fun inspectUri(
    context: Context,
    uri: Uri,
    musicRecognitionEnabled: Boolean = true,
    manualConfirmEnabled: Boolean = true,
  ): MusicVideoItem = withContext(Dispatchers.IO) {
    val (queriedName, queriedSize) = queryDisplayInfo(context, uri)
    var displayName = queriedName
    val containerMime = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")
    var title = ""
    var artist = ""
    var album = ""
    var genre = ""
    var author = ""
    var durationMs = 0L
    var width = 0
    var height = 0
    var hasAudioFlag = false
    var hasVideoFlag = false

    val retriever = MediaMetadataRetriever()
    try {
      retriever.setDataSource(context, uri)
      title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
      artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
      album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
      genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
      author = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR).orEmpty()
      durationMs =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      width =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
      height =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
      hasAudioFlag =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
          .equals("yes", ignoreCase = true)
      hasVideoFlag =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
          .equals("yes", ignoreCase = true)
    } catch (_: Exception) {
      // Fallback to MediaExtractor below
    } finally {
      runCatching { retriever.release() }
    }

    var audioMime = ""
    var videoMime = ""
    var sampleRate = 0
    var channels = 0
    var audioTrackCount = 0
    var videoTrackCount = 0

    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(context, uri, null)
      for (i in 0 until extractor.trackCount) {
        val format: MediaFormat = extractor.getTrackFormat(i)
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
        if (mime.startsWith("audio/")) {
          hasAudioFlag = true
          audioTrackCount++
          if (audioMime.isEmpty()) {
            audioMime = mime
            sampleRate = format.getSafeInt(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            channels = format.getSafeInt(MediaFormat.KEY_CHANNEL_COUNT, 2)
          }
        }
        if (mime.startsWith("video/")) {
          hasVideoFlag = true
          videoTrackCount++
          if (videoMime.isEmpty()) {
            videoMime = mime
            if (width <= 0) width = format.getSafeInt(MediaFormat.KEY_WIDTH, 0)
            if (height <= 0) height = format.getSafeInt(MediaFormat.KEY_HEIGHT, 0)
          }
        }
      }
    } catch (_: Exception) {
      // Leave defaults safely
    } finally {
      runCatching { extractor.release() }
    }

    if (displayName.isBlank()) {
      displayName = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    classifyMetadata(
      RawVideoMetadata(
        uri = uri.toString(),
        displayName = displayName,
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        author = author,
        durationMs = durationMs,
        width = width,
        height = height,
        hasAudioTrack = hasAudioFlag,
        hasVideoTrack = hasVideoFlag,
        audioMimeType = audioMime,
        videoMimeType = videoMime,
        sampleRateHz = sampleRate,
        channelCount = channels,
        musicRecognitionEnabled = musicRecognitionEnabled,
        containerMimeType = containerMime,
        fileSizeBytes = queriedSize,
        audioTrackCount = audioTrackCount,
        videoTrackCount = videoTrackCount,
        manualConfirmEnabled = manualConfirmEnabled,
      )
    )
  }

  private fun containsTokenOrPhrase(haystack: String, needle: String): Boolean {
    val idx = haystack.indexOf(needle)
    if (idx < 0) return false
    return if (needle.length <= 3) {
      val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
      val afterIdx = idx + needle.length
      val afterOk = afterIdx >= haystack.length || !haystack[afterIdx].isLetterOrDigit()
      beforeOk && afterOk
    } else {
      true
    }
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

  private fun MediaFormat.getSafeInt(key: String, default: Int): Int =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
}
