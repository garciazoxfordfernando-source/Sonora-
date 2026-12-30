package com.sonora.musiclocal.player.analysis

import com.sonora.contract.EstimatedMusicSegment
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.SongPhase
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer

/**
 * Reusable zero-allocation snapshot holding all intelligent musical analysis features for a single
 * visual frame. Updated lock-free from [AudioAnalysisEngine] and masked per-effect by
 * [applyConfiguration] so disabling any feature removes only its visual influence.
 */
class MusicalFeatureState(
  val segmentCount: Int = AudioVisualizerAnalyzer.SEGMENT_COUNT,
  val bandCount: Int = BAND_COUNT,
) {
  companion object {
    const val BAND_COUNT = 12
  }

  var bass: Float = 0f
  var mid: Float = 0f
  var high: Float = 0f
  var overall: Float = 0f
  var impact: Float = 0f
  var vocalActivity: Float = 0f
  var rhythm: Float = 0f
  var tempoBpm: Float = 120f
  var tempoPhase: Float = 0f
  var melody: Float = 0f
  var melodyPitchNorm: Float = 0.5f
  var energy: Float = 0f
  var transition: Float = 0f
  var songPhase: SongPhase = SongPhase.SILENCE
  var endingFadeFactor: Float = 1f
  var rhythmPattern: Float = 0f
  var intensityDelta: Float = 0f
  var beatAnticipation: Float = 0f
  var bassPattern: Float = 0f
  var midPattern: Float = 0f
  var highPattern: Float = 0f
  var estimatedSegment: EstimatedMusicSegment = EstimatedMusicSegment.UNKNOWN
  val segments: FloatArray = FloatArray(segmentCount)
  val bands: FloatArray = FloatArray(bandCount)

  fun clear() {
    bass = 0f
    mid = 0f
    high = 0f
    overall = 0f
    impact = 0f
    vocalActivity = 0f
    rhythm = 0f
    tempoPhase = 0f
    melody = 0f
    melodyPitchNorm = 0.5f
    energy = 0f
    transition = 0f
    songPhase = SongPhase.SILENCE
    endingFadeFactor = 1f
    rhythmPattern = 0f
    intensityDelta = 0f
    beatAnticipation = 0f
    bassPattern = 0f
    midPattern = 0f
    highPattern = 0f
    estimatedSegment = EstimatedMusicSegment.UNKNOWN
    segments.fill(0f)
    bands.fill(0f)
  }

  fun copyFrom(source: MusicalFeatureState) {
    bass = source.bass
    mid = source.mid
    high = source.high
    overall = source.overall
    impact = source.impact
    vocalActivity = source.vocalActivity
    rhythm = source.rhythm
    tempoBpm = source.tempoBpm
    tempoPhase = source.tempoPhase
    melody = source.melody
    melodyPitchNorm = source.melodyPitchNorm
    energy = source.energy
    transition = source.transition
    songPhase = source.songPhase
    endingFadeFactor = source.endingFadeFactor
    rhythmPattern = source.rhythmPattern
    intensityDelta = source.intensityDelta
    beatAnticipation = source.beatAnticipation
    bassPattern = source.bassPattern
    midPattern = source.midPattern
    highPattern = source.highPattern
    estimatedSegment = source.estimatedSegment
    val sn = minOf(segments.size, source.segments.size)
    for (i in 0 until sn) segments[i] = source.segments[i]
    val bn = minOf(bands.size, source.bands.size)
    for (i in 0 until bn) bands[i] = source.bands[i]
  }

  /**
   * Produces a feature-masked copy into [out] strictly respecting the user's per-effect choices.
   * No musical feature is forced on; disabled features contribute exactly 0f.
   */
  fun applyConfigurationInto(out: MusicalFeatureState, config: EffectConfiguration) {
    val g = config.intensity
    val fade = endingFadeFactor.coerceIn(0f, 1f)

    val useVocals = config.isEnabled(MusicalFeature.VOCALS)
    val useImpacts = config.isEnabled(MusicalFeature.IMPACTS)
    val useBass = config.isEnabled(MusicalFeature.BASS)
    val useMid = config.isEnabled(MusicalFeature.MID)
    val useHigh = config.isEnabled(MusicalFeature.HIGH)
    val useRhythm = config.isEnabled(MusicalFeature.RHYTHM)
    val useTempo = config.isEnabled(MusicalFeature.TEMPO)
    val useMelody = config.isEnabled(MusicalFeature.MELODY)
    val useEnergy = config.isEnabled(MusicalFeature.ENERGY)
    val useTransitions = config.isEnabled(MusicalFeature.TRANSITIONS)

    out.bass = if (useBass) (bass * g * fade).coerceIn(0f, 1f) else 0f
    out.mid = if (useMid) (mid * g * fade).coerceIn(0f, 1f) else 0f
    out.high = if (useHigh) (high * g * fade).coerceIn(0f, 1f) else 0f
    out.impact = if (useImpacts) (impact * g * fade).coerceIn(0f, 1f) else 0f
    out.vocalActivity = if (useVocals) (vocalActivity * g * fade).coerceIn(0f, 1f) else 0f
    out.rhythm = if (useRhythm) (rhythm * g * fade).coerceIn(0f, 1f) else 0f
    out.tempoBpm = if (useTempo) tempoBpm else 120f
    out.tempoPhase = if (useTempo) tempoPhase else 0f
    out.melody = if (useMelody) (melody * g * fade).coerceIn(0f, 1f) else 0f
    out.melodyPitchNorm = if (useMelody) melodyPitchNorm else 0.5f
    out.energy = if (useEnergy) (energy * g * fade).coerceIn(0f, 1f) else 0f
    out.transition = if (useTransitions) (transition * g * fade).coerceIn(0f, 1f) else 0f
    out.songPhase = songPhase
    out.endingFadeFactor = fade
    out.rhythmPattern = if (useRhythm) rhythmPattern else 0f
    out.intensityDelta = if (useEnergy || useTransitions) intensityDelta else 0f
    out.beatAnticipation = if (useRhythm || useTempo) beatAnticipation else 0f
    out.bassPattern = if (useBass) bassPattern else 0f
    out.midPattern = if (useMid) midPattern else 0f
    out.highPattern = if (useHigh) highPattern else 0f
    out.estimatedSegment = estimatedSegment

    // Derive combined overall strictly from enabled features (0f if user disabled all features)
    var sum = 0f
    var maxActive = 0f
    var enabledCount = 0
    if (useBass) { sum += out.bass; if (out.bass > maxActive) maxActive = out.bass; enabledCount++ }
    if (useMid) { sum += out.mid; if (out.mid > maxActive) maxActive = out.mid; enabledCount++ }
    if (useHigh) { sum += out.high; if (out.high > maxActive) maxActive = out.high; enabledCount++ }
    if (useVocals) { sum += out.vocalActivity * 1.15f; if (out.vocalActivity > maxActive) maxActive = out.vocalActivity; enabledCount++ }
    if (useImpacts) { sum += out.impact; if (out.impact > maxActive) maxActive = out.impact; enabledCount++ }
    if (useRhythm) { sum += out.rhythm; if (out.rhythm > maxActive) maxActive = out.rhythm; enabledCount++ }
    if (useMelody) { sum += out.melody; if (out.melody > maxActive) maxActive = out.melody; enabledCount++ }
    if (useEnergy) { sum += out.energy; if (out.energy > maxActive) maxActive = out.energy; enabledCount++ }
    if (useTransitions) { sum += out.transition * 0.8f; if (out.transition > maxActive) maxActive = out.transition; enabledCount++ }

    out.overall =
      if (enabledCount == 0) {
        0f
      } else {
        ((sum / enabledCount) * 0.55f + maxActive * 0.45f).coerceIn(0f, 1f)
      }

    // Recompute spectrum bands respecting enabled frequency / vocal / melody masks
    val bn = minOf(out.bands.size, bands.size)
    for (i in 0 until bn) {
      val base = bands[i] * g * fade
      val masked =
        when {
          i <= 2 -> if (useBass) base else 0f
          i <= 7 -> {
            val midPart = if (useMid) base else 0f
            val vocalPart = if (useVocals) base * vocalActivity * 1.25f else 0f
            val melodyPart = if (useMelody) melody * 0.48f else 0f
            maxOf(midPart, vocalPart, melodyPart)
          }
          else -> {
            val highPart = if (useHigh) base else 0f
            val melodyPart = if (useMelody) melody * 0.35f else 0f
            maxOf(highPart, melodyPart)
          }
        }
      val beatLift = if (useImpacts && i <= 4) out.impact * (0.35f - i * 0.05f) else 0f
      out.bands[i] = (masked + beatLift).coerceIn(0f, 1f)
    }

    val sn = minOf(out.segments.size, segments.size)
    for (i in 0 until sn) {
      val bandSlot = (i % bn)
      val bVal = out.bands[bandSlot]
      val env = if (useEnergy) out.energy * 0.25f else 0f
      val rhy = if (useRhythm) out.rhythm * 0.22f else 0f
      val voc = if (useVocals && i % 3 == 1) out.vocalActivity * 0.35f else 0f
      val imp = if (useImpacts && i % 4 == 0) out.impact * 0.30f else 0f
      val tr = if (useTransitions) out.transition * 0.25f else 0f
      out.segments[i] = (bVal * 0.72f + env + rhy + voc + imp + tr).coerceIn(0f, 1f)
    }
  }
}
