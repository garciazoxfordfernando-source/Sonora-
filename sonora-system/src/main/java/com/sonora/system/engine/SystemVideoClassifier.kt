package com.sonora.system.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.util.Locale

/**
 * Clasificador en dos fases de vídeos musicales dentro de Sonora System.
 * Principio: nunca identifica un videoclip únicamente por extensión de archivo.
 */
object SystemVideoClassifier {

  const val CLASS_MUSIC_VIDEO = "MUSIC_VIDEO"
  const val CLASS_PROBABLE_MUSIC_VIDEO = "PROBABLE_MUSIC_VIDEO"
  const val CLASS_OTHER_VIDEO = "OTHER_VIDEO"

  data class ClassificationResult(
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val classification: String,
    val confidenceScore: Float,
    val reasonSummary: String,
  )

  private val musicKeywords =
    listOf(
      "official video", "video oficial", "official music video", "music video",
      "videoclip", "lyric video", "lyrics", "feat", "ft.", "remix",
      "live session", "acústico", "acoustic", "concert", "concierto",
      "en vivo", "vevo", "mv", "ost", "audio oficial", "visualizer",
    )

  private val nonMusicKeywords =
    listOf(
      "screenrecord", "screen_record", "screen recording", "grabación de pantalla",
      "whatsapp", "tiktok", "dsc_", "img_", "pxl_", "vid_20",
      "tutorial", "gameplay", "podcast", "entrevista", "documental",
      "película", "movie", "trailer", "vlog", "captura", "meme",
    )

  fun classifyBySignals(
    uriString: String,
    displayName: String,
    mimeType: String,
    durationMs: Long,
    sizeBytes: Long,
    hasAudioTrack: Boolean = true,
    hasArtistMetadata: Boolean = false,
    hasAlbumMetadata: Boolean = false,
    audioBitrateBps: Int = 0,
  ): ClassificationResult {
    val lowerName = displayName.lowercase(Locale.ROOT)
    var score = 0.0f
    val reasons = mutableListOf<String>()

    // Fase 1: validez técnica mínima (nunca decide solo por extensión)
    if (!hasAudioTrack) {
      return ClassificationResult(
        uri = uriString,
        displayName = displayName,
        mimeType = mimeType,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        classification = CLASS_OTHER_VIDEO,
        confidenceScore = 0.05f,
        reasonSummary = "Sin pista de audio detectada",
      )
    }

    // Fase 2: señales combinadas de contenido musical
    if (durationMs in 60_000L..540_000L) {
      score += 0.30f
      reasons += "Duración típica de canción (1–9 min)"
    } else if (durationMs in 30_000L..780_000L) {
      score += 0.14f
    } else if (durationMs > 2_400_000L) {
      score -= 0.25f
      reasons += "Duración larga (>40 min)"
    }

    if (musicKeywords.any { lowerName.contains(it) }) {
      score += 0.42f
      reasons += "Título con indicadores musicales"
    }
    if (displayName.contains(" - ")) {
      score += 0.18f
      reasons += "Patrón Artista - Título"
    }
    if (hasArtistMetadata) {
      score += 0.25f
      reasons += "Metadato de artista presente"
    }
    if (hasAlbumMetadata) {
      score += 0.15f
      reasons += "Metadato de álbum presente"
    }
    if (audioBitrateBps >= 128_000) {
      score += 0.10f
      reasons += "Bitrate de audio compatible con música"
    }
    if (nonMusicKeywords.any { lowerName.contains(it) }) {
      score -= 0.40f
      reasons += "Indicadores de grabación personal/otro contenido"
    }

    val clamped = score.coerceIn(0f, 1f)
    val classification =
      when {
        clamped >= 0.58f -> CLASS_MUSIC_VIDEO
        clamped >= 0.34f -> CLASS_PROBABLE_MUSIC_VIDEO
        else -> CLASS_OTHER_VIDEO
      }

    return ClassificationResult(
      uri = uriString,
      displayName = displayName,
      mimeType = mimeType,
      durationMs = durationMs,
      sizeBytes = sizeBytes,
      classification = classification,
      confidenceScore = clamped,
      reasonSummary = if (reasons.isEmpty()) "Evaluado por señales combinadas" else reasons.joinToString(" · "),
    )
  }

  fun inspectUri(context: Context, uri: Uri): ClassificationResult {
    val resolver = context.contentResolver
    var name = uri.lastPathSegment ?: "video"
    var size = 0L
    val mime = resolver.getType(uri) ?: "video/*"

    runCatching {
      resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
          if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
          if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
        }
      }
    }

    var durationMs = 0L
    var hasAudio = true
    var hasArtist = false
    var hasAlbum = false
    var bitrate = 0
    val retriever = MediaMetadataRetriever()
    try {
      retriever.setDataSource(context, uri)
      durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "no"
      hasArtist = !retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).isNullOrBlank()
      hasAlbum = !retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).isNullOrBlank()
      bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
    } catch (_: Throwable) {
      // Mantiene valores seguros sin bloquear si el contenedor no permite extracción completa
    } finally {
      runCatching { retriever.release() }
    }

    return classifyBySignals(
      uriString = uri.toString(),
      displayName = name,
      mimeType = mime,
      durationMs = durationMs,
      sizeBytes = size,
      hasAudioTrack = hasAudio,
      hasArtistMetadata = hasArtist,
      hasAlbumMetadata = hasAlbum,
      audioBitrateBps = bitrate,
    )
  }

  fun toJson(result: ClassificationResult): String {
    fun esc(s: String): String =
      s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
    return buildString {
      append("{")
      append("\"uri\":\"").append(esc(result.uri)).append("\",")
      append("\"displayName\":\"").append(esc(result.displayName)).append("\",")
      append("\"mimeType\":\"").append(esc(result.mimeType)).append("\",")
      append("\"durationMs\":").append(result.durationMs).append(",")
      append("\"sizeBytes\":").append(result.sizeBytes).append(",")
      append("\"classification\":\"").append(esc(result.classification)).append("\",")
      append("\"confidenceScore\":").append(result.confidenceScore).append(",")
      append("\"reasonSummary\":\"").append(esc(result.reasonSummary)).append("\"")
      append("}")
    }
  }
}
