package com.sonora.system.engine

import com.sonora.system.data.PlaybackHistoryEntity
import com.sonora.system.data.SystemVideoEntity
import java.util.Locale

/**
 * Utilidades de biblioteca inteligente de Sonora System.
 * Nunca copia ni elimina archivos del dispositivo: solo detecta duplicados,
 * entradas incompletas/ilegibles, etiquetas inteligentes y estadísticas reales de reproducción.
 */
object SmartMusicLibrary {

  data class DuplicateGroup(
    val signatureKey: String,
    val reason: String,
    val items: List<SystemVideoEntity>,
  )

  data class ProblemItem(
    val uri: String,
    val displayName: String,
    val issue: String,
  )

  data class PlaybackStats(
    val totalPlays: Int,
    val completedPlays: Int,
    val totalListeningMs: Long,
    val mostPlayedUri: String?,
    val mostPlayedTitle: String?,
    val mostPlayedCount: Int,
  )

  data class LibraryHealthReport(
    val totalItems: Int,
    val duplicateGroups: List<DuplicateGroup>,
    val duplicateCount: Int,
    val unreadableOrIncomplete: List<ProblemItem>,
    val smartTagCounts: Map<String, Int>,
  )

  /**
   * Detecta posibles duplicados por:
   * 1) Tamaño exacto (> 0) + duración redondeada al segundo.
   * 2) Nombre normalizado (sin extensión/espacios extra) + duración redondeada.
   */
  fun detectDuplicates(items: List<SystemVideoEntity>): List<DuplicateGroup> {
    if (items.size < 2) return emptyList()
    val groups = mutableListOf<DuplicateGroup>()
    val seenUris = mutableSetOf<String>()

    // Grupo 1: coincidencia fuerte por tamaño exacto y duración
    val bySizeAndDur =
      items
        .filter { it.sizeBytes > 0L && it.durationMs > 0L }
        .groupBy { "${it.sizeBytes}|${it.durationMs / 1000L}" }
    for ((key, list) in bySizeAndDur) {
      if (list.size >= 2) {
        groups += DuplicateGroup(
          signatureKey = "size:$key",
          reason = "Mismo tamaño y duración",
          items = list,
        )
        list.forEach { seenUris += it.uri }
      }
    }

    // Grupo 2: coincidencia por nombre normalizado y duración (si no fue agrupado ya)
    val byNameAndDur =
      items
        .filter { it.uri !in seenUris && it.durationMs > 0L }
        .groupBy { "${normalizeDisplayName(it.displayName)}|${it.durationMs / 2000L}" }
    for ((key, list) in byNameAndDur) {
      val norm = key.substringBefore('|')
      if (norm.length >= 3 && list.size >= 2) {
        groups += DuplicateGroup(
          signatureKey = "name:$key",
          reason = "Mismo nombre y duración similar",
          items = list,
        )
      }
    }
    return groups
  }

  /**
   * Identifica archivos incompletos o con metadatos ilegibles sin borrar nada del almacenamiento.
   */
  fun detectIncompleteOrUnreadable(items: List<SystemVideoEntity>): List<ProblemItem> {
    val problems = mutableListOf<ProblemItem>()
    for (item in items) {
      val issue =
        when {
          item.uri.isBlank() -> "URI vacía o inválida"
          item.sizeBytes <= 0L && item.durationMs <= 0L -> "Archivo vacío o ilegible"
          item.durationMs <= 0L -> "Duración desconocida o contenedor incompleto"
          item.mimeType.isBlank() -> "Tipo multimedia desconocido"
          else -> null
        }
      if (issue != null) {
        problems += ProblemItem(item.uri, item.displayName, issue)
      }
    }
    return problems
  }

  /**
   * Etiquetas inteligentes deterministas para una entrada de la biblioteca.
   */
  fun generateVideoTags(item: SystemVideoEntity): List<String> {
    val tags = LinkedHashSet<String>()
    when (item.classification) {
      SystemVideoClassifier.CLASS_MUSIC_VIDEO -> tags += "Videoclip"
      SystemVideoClassifier.CLASS_PROBABLE_MUSIC_VIDEO -> tags += "Probable musical"
      else -> tags += "Vídeo"
    }
    when {
      item.durationMs in 1L..59_999L -> tags += "Corto"
      item.durationMs in 60_000L..360_000L -> tags += "Estándar"
      item.durationMs > 360_000L -> tags += "Larga duración"
    }
    val lower = item.displayName.lowercase(Locale.ROOT)
    if (lower.contains("live") || lower.contains("en vivo") || lower.contains("concierto")) {
      tags += "En vivo"
    }
    if (lower.contains("remix")) tags += "Remix"
    if (lower.contains("acoustic") || lower.contains("acústico")) tags += "Acústico"
    if (item.isManualClassification) tags += "Manual"
    return tags.toList()
  }

  fun analyzeLibrary(items: List<SystemVideoEntity>): LibraryHealthReport {
    val duplicates = detectDuplicates(items)
    val problems = detectIncompleteOrUnreadable(items)
    val tagCounts = LinkedHashMap<String, Int>()
    for (item in items) {
      for (tag in generateVideoTags(item)) {
        tagCounts[tag] = (tagCounts[tag] ?: 0) + 1
      }
    }
    val extraDuplicateCount = duplicates.sumOf { (it.items.size - 1).coerceAtLeast(0) }
    return LibraryHealthReport(
      totalItems = items.size,
      duplicateGroups = duplicates,
      duplicateCount = extraDuplicateCount,
      unreadableOrIncomplete = problems,
      smartTagCounts = tagCounts,
    )
  }

  fun computePlaybackStats(history: List<PlaybackHistoryEntity>): PlaybackStats {
    if (history.isEmpty()) {
      return PlaybackStats(0, 0, 0L, null, null, 0)
    }
    var completed = 0
    var totalMs = 0L
    val countsByUri = HashMap<String, Int>()
    val titleByUri = HashMap<String, String>()
    for (entry in history) {
      if (entry.completed) completed++
      totalMs += entry.durationPlayedMs.coerceAtLeast(0L)
      countsByUri[entry.mediaUri] = (countsByUri[entry.mediaUri] ?: 0) + 1
      if (!titleByUri.containsKey(entry.mediaUri) && entry.title.isNotBlank()) {
        titleByUri[entry.mediaUri] = entry.title
      }
    }
    val top = countsByUri.maxByOrNull { it.value }
    return PlaybackStats(
      totalPlays = history.size,
      completedPlays = completed,
      totalListeningMs = totalMs,
      mostPlayedUri = top?.key,
      mostPlayedTitle = top?.key?.let { titleByUri[it] },
      mostPlayedCount = top?.value ?: 0,
    )
  }

  private fun normalizeDisplayName(raw: String): String {
    val withoutExt = raw.substringBeforeLast('.')
    return withoutExt
      .lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9áéíóúñ ]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }
}
