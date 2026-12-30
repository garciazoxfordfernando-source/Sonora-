package com.sonora.system.engine

import java.util.Locale

/**
 * Análisis musical algorítmico local (sin nube ni dependencias nativas).
 * Todas las clasificaciones de género, instrumentos y segmentos se etiquetan explícitamente
 * como estimaciones algorítmicas locales, nunca como identificaciones infalibles.
 */
object SmartAudioIntelligence {

  const val ESTIMATE_DISCLAIMER =
    "Estimación algorítmica local basada en señales acústicas y metadatos; puede variar respecto a la clasificación real."

  enum class EnergyLevel(val label: String) {
    LOW("Baja"),
    MEDIUM("Media"),
    HIGH("Alta"),
    INTENSE("Intensa"),
  }

  data class SegmentEstimate(
    val name: String,
    val startFraction: Float,
    val endFraction: Float,
    val energyLabel: String,
  )

  data class AudioProfile(
    val uri: String,
    val estimatedGenre: String,
    val confidence: Float,
    val isEstimate: Boolean = true,
    val predominantInstruments: List<String>,
    val energyLevel: EnergyLevel,
    val tempoBpm: Float,
    val intensityShifts: Int,
    val acousticPattern: String,
    val estimatedSegments: List<SegmentEstimate>,
    val smartTags: List<String>,
    val disclaimer: String = ESTIMATE_DISCLAIMER,
  )

  fun analyze(
    uri: String,
    title: String,
    artist: String,
    album: String,
    durationMs: Long,
    avgBass: Float,
    avgMid: Float,
    avgHigh: Float,
    avgEnergy: Float,
    tempoBpm: Float,
    vocalRatio: Float,
    intensityShifts: Int = 0,
  ): AudioProfile {
    val bass = avgBass.coerceIn(0f, 1f)
    val mid = avgMid.coerceIn(0f, 1f)
    val high = avgHigh.coerceIn(0f, 1f)
    val energy = avgEnergy.coerceIn(0f, 1f)
    val vocal = vocalRatio.coerceIn(0f, 1f)
    val bpm = tempoBpm.coerceIn(60f, 200f)
    val metaLower = "$title $artist $album".lowercase(Locale.ROOT)

    val (genre, genreConf) = estimateGenre(metaLower, bass, mid, high, energy, bpm, vocal)
    val instruments = estimateInstruments(bass, mid, high, energy, bpm, vocal)
    val energyLevel =
      when {
        energy >= 0.78f -> EnergyLevel.INTENSE
        energy >= 0.54f -> EnergyLevel.HIGH
        energy >= 0.30f -> EnergyLevel.MEDIUM
        else -> EnergyLevel.LOW
      }
    val acousticPattern = classifyAcousticPattern(bass, mid, high, energy, bpm, intensityShifts)
    val segments = estimateSegments(durationMs, energy, vocal, intensityShifts)
    val tags = buildSmartTags(energyLevel, bpm, bass, vocal, instruments, durationMs, intensityShifts)

    return AudioProfile(
      uri = uri,
      estimatedGenre = genre,
      confidence = genreConf,
      isEstimate = true,
      predominantInstruments = instruments,
      energyLevel = energyLevel,
      tempoBpm = bpm,
      intensityShifts = intensityShifts.coerceAtLeast(0),
      acousticPattern = acousticPattern,
      estimatedSegments = segments,
      smartTags = tags,
    )
  }

  private fun estimateGenre(
    metaLower: String,
    bass: Float,
    mid: Float,
    high: Float,
    energy: Float,
    bpm: Float,
    vocal: Float,
  ): Pair<String, Float> {
    // Pistas de metadatos suaves (nunca únicas ni definitivas)
    val keywordMatch =
      when {
        listOf("electronic", "edm", "house", "techno", "trance", "synth", "remix").any { metaLower.contains(it) } ->
          "Electrónica (est.)" to 0.72f
        listOf("hip hop", "hip-hop", "rap", "trap", "drill").any { metaLower.contains(it) } ->
          "Hip-Hop / Trap (est.)" to 0.72f
        listOf("rock", "metal", "punk", "grunge", "guitar").any { metaLower.contains(it) } ->
          "Rock / Alternativo (est.)" to 0.70f
        listOf("reggaeton", "urbano", "latin", "salsa", "bachata").any { metaLower.contains(it) } ->
          "Latina / Urbana (est.)" to 0.70f
        listOf("acoustic", "acústico", "unplugged", "folk", "ballad").any { metaLower.contains(it) } ->
          "Acústica / Balada (est.)" to 0.68f
        listOf("classical", "clásica", "orchestra", "symphony", "piano", "ost").any { metaLower.contains(it) } ->
          "Instrumental / Clásica (est.)" to 0.68f
        listOf("jazz", "soul", "blues", "lofi", "lo-fi").any { metaLower.contains(it) } ->
          "Jazz / Soul / Lo-Fi (est.)" to 0.66f
        else -> null
      }
    if (keywordMatch != null) return keywordMatch

    // Estimación puramente acústica (confianza moderada honesta)
    return when {
      bpm >= 120f && bass >= 0.58f && high >= 0.40f && energy >= 0.58f -> "Electrónica / Dance (est.)" to 0.56f
      bpm in 75f..108f && bass >= 0.56f && vocal >= 0.35f -> "Hip-Hop / Urbana (est.)" to 0.52f
      energy >= 0.62f && mid >= 0.52f && high >= 0.42f -> "Rock / Intensa (est.)" to 0.50f
      vocal >= 0.48f && bpm in 92f..132f && mid >= 0.42f -> "Pop / Vocal (est.)" to 0.50f
      vocal < 0.25f && energy < 0.42f -> "Instrumental / Ambiente (est.)" to 0.48f
      vocal >= 0.30f && energy < 0.46f -> "Acústica / Suave (est.)" to 0.46f
      else -> "Mixta / Indeterminada (est.)" to 0.30f
    }
  }

  private fun estimateInstruments(
    bass: Float,
    mid: Float,
    high: Float,
    energy: Float,
    bpm: Float,
    vocal: Float,
  ): List<String> {
    val result = mutableListOf<String>()
    if (vocal >= 0.42f) result += "Voz predominante (est.)"
    if (bass >= 0.55f) result += if (bpm in 115f..145f) "Bajo / Bombo rítmico (est.)" else "Bajo profundo (est.)"
    if (mid >= 0.52f && vocal < 0.58f) result += "Guitarras / Teclados (est.)"
    if (high >= 0.48f && energy >= 0.50f) result += "Percusión aguda / Hi-hats (est.)"
    if (high >= 0.42f && bass >= 0.45f && bpm >= 118f) result += "Sintetizadores (est.)"
    if (energy < 0.38f && vocal < 0.28f && mid >= 0.30f) result += "Cuerdas / Pad ambiental (est.)"
    if (result.isEmpty()) result += "Mezcla equilibrada (est.)"
    return result
  }

  private fun classifyAcousticPattern(
    bass: Float,
    mid: Float,
    high: Float,
    energy: Float,
    bpm: Float,
    intensityShifts: Int,
  ): String =
    when {
      intensityShifts >= 6 -> "Dinámica variable con cambios marcados"
      bass > mid + 0.16f && bass > high + 0.16f -> "Pulso dominante en graves"
      energy >= 0.65f && bpm >= 118f -> "Patrón rítmico constante y energético"
      high > bass + 0.12f -> "Textura brillante con presencia en agudos"
      energy < 0.32f -> "Perfil suave y estable"
      else -> "Balance armónico estándar"
    }

  private fun estimateSegments(
    durationMs: Long,
    energy: Float,
    vocal: Float,
    intensityShifts: Int,
  ): List<SegmentEstimate> {
    if (durationMs < 25_000L) {
      return listOf(SegmentEstimate("Cuerpo principal (est.)", 0f, 1f, if (energy >= 0.5f) "Alta" else "Media"))
    }
    val hasBridge = durationMs >= 135_000L || intensityShifts >= 4
    val chorusLabel = if (energy >= 0.52f) "Alta" else "Media"
    val verseLabel = if (vocal >= 0.35f) "Media" else "Baja"
    return if (hasBridge) {
      listOf(
        SegmentEstimate("Intro (est.)", 0.00f, 0.10f, "Baja"),
        SegmentEstimate("Verso (est.)", 0.10f, 0.32f, verseLabel),
        SegmentEstimate("Coro (est.)", 0.32f, 0.52f, chorusLabel),
        SegmentEstimate("Verso / Puente (est.)", 0.52f, 0.72f, verseLabel),
        SegmentEstimate("Coro final (est.)", 0.72f, 0.90f, chorusLabel),
        SegmentEstimate("Final (est.)", 0.90f, 1.00f, "Baja"),
      )
    } else {
      listOf(
        SegmentEstimate("Intro (est.)", 0.00f, 0.12f, "Baja"),
        SegmentEstimate("Verso (est.)", 0.12f, 0.45f, verseLabel),
        SegmentEstimate("Coro (est.)", 0.45f, 0.85f, chorusLabel),
        SegmentEstimate("Final (est.)", 0.85f, 1.00f, "Baja"),
      )
    }
  }

  private fun buildSmartTags(
    energyLevel: EnergyLevel,
    bpm: Float,
    bass: Float,
    vocal: Float,
    instruments: List<String>,
    durationMs: Long,
    intensityShifts: Int,
  ): List<String> {
    val tags = LinkedHashSet<String>()
    tags += when (energyLevel) {
      EnergyLevel.INTENSE, EnergyLevel.HIGH -> "Energética"
      EnergyLevel.MEDIUM -> "Moderada"
      EnergyLevel.LOW -> "Relajada"
    }
    if (vocal >= 0.44f) tags += "Vocal"
    else if (vocal < 0.22f) tags += "Instrumental"
    if (bass >= 0.56f) tags += "Graves potentes"
    if (bpm >= 122f) tags += "Rítmica"
    else if (bpm <= 88f) tags += "Tempo lento"
    if (intensityShifts >= 5) tags += "Dinámica"
    if (durationMs >= 360_000L) tags += "Larga duración"
    if (instruments.any { it.contains("Sintetizadores") }) tags += "Electrónica"
    return tags.toList()
  }

  fun toJson(profile: AudioProfile): String {
    fun esc(s: String): String =
      s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
    return buildString {
      append("{")
      append("\"uri\":\"").append(esc(profile.uri)).append("\",")
      append("\"estimatedGenre\":\"").append(esc(profile.estimatedGenre)).append("\",")
      append("\"confidence\":").append(profile.confidence).append(",")
      append("\"isEstimate\":true,")
      append("\"energyLevel\":\"").append(profile.energyLevel.name).append("\",")
      append("\"tempoBpm\":").append(profile.tempoBpm).append(",")
      append("\"intensityShifts\":").append(profile.intensityShifts).append(",")
      append("\"acousticPattern\":\"").append(esc(profile.acousticPattern)).append("\",")
      append("\"instruments\":[")
      profile.predominantInstruments.forEachIndexed { idx, inst ->
        if (idx > 0) append(",")
        append("\"").append(esc(inst)).append("\"")
      }
      append("],")
      append("\"smartTags\":[")
      profile.smartTags.forEachIndexed { idx, tag ->
        if (idx > 0) append(",")
        append("\"").append(esc(tag)).append("\"")
      }
      append("],")
      append("\"segments\":[")
      profile.estimatedSegments.forEachIndexed { idx, seg ->
        if (idx > 0) append(",")
        append("{\"name\":\"").append(esc(seg.name))
          .append("\",\"start\":").append(seg.startFraction)
          .append(",\"end\":").append(seg.endFraction)
          .append(",\"energy\":\"").append(esc(seg.energyLabel)).append("\"}")
      }
      append("],")
      append("\"disclaimer\":\"").append(esc(profile.disclaimer)).append("\"")
      append("}")
    }
  }

  fun segmentsToJson(segments: List<SegmentEstimate>): String {
    fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
    return buildString {
      append("[")
      segments.forEachIndexed { idx, seg ->
        if (idx > 0) append(",")
        append("{\"name\":\"").append(esc(seg.name))
          .append("\",\"start\":").append(seg.startFraction)
          .append(",\"end\":").append(seg.endFraction)
          .append(",\"energy\":\"").append(esc(seg.energyLabel)).append("\"}")
      }
      append("]")
    }
  }
}
