package com.sonora.musiclocal.player.analysis

import kotlin.math.abs

/**
 * Estimates vocal activity (NOT simply raw mid-band energy) by combining:
 * 1. Vocal formant dominance (~340Hz-3.4kHz vs flanking sub-bass/cymbals).
 * 2. Syllabic amplitude modulation (human voice breathes & articulates at ~2-8 Hz, unlike steady pads).
 * 3. Zero-crossing rate plausibility (separates voiced vocals from hiss/noise/sub-bass).
 * 4. Hysteresis + smooth hangover so voice phrases feel natural without rapid flickering.
 *
 * NOTE: Strictly an acoustic approximation from mixed stereo PCM, never guaranteed infallible.
 */
class VocalActivityDetector {
  private var fastVocalEnv: Float = 0f
  private var slowVocalEnv: Float = 0f
  private var modulationAvg: Float = 0f
  private var activitySmoothed: Float = 0f
  private var hangoverFrames: Int = 0

  fun update(
    vocalBandEnergy: Float,
    flankBandEnergy: Float,
    totalEnergy: Float,
    zeroCrossingRateHz: Float,
    percussionSpike: Float,
    windowDtSec: Float,
  ): Float {
    if (totalEnergy < 0.045f) {
      hangoverFrames = (hangoverFrames - 1).coerceAtLeast(0)
      val decay = if (hangoverFrames > 0) 0.94f else 0.80f
      activitySmoothed *= decay
      fastVocalEnv *= 0.85f
      slowVocalEnv *= 0.92f
      modulationAvg *= 0.86f
      return activitySmoothed.coerceIn(0f, 1f)
    }

    // 1. Formant dominance ratio (suppresses bass-only drops & hi-hat walls)
    val ratio = vocalBandEnergy / (flankBandEnergy + 0.08f)
    val dominanceScore = ((ratio - 0.82f) / 1.15f).coerceIn(0f, 1f)

    // 2. Syllabic modulation (voiced articulation creates gentle envelope ripple vs flat drone)
    val prevFast = fastVocalEnv
    fastVocalEnv += (vocalBandEnergy - fastVocalEnv) * (windowDtSec * 14f).coerceIn(0.08f, 0.55f)
    slowVocalEnv += (vocalBandEnergy - slowVocalEnv) * (windowDtSec * 2.1f).coerceIn(0.01f, 0.14f)
    val ripple = abs(fastVocalEnv - slowVocalEnv) / (slowVocalEnv + 0.12f)
    val delta = abs(fastVocalEnv - prevFast) / (slowVocalEnv + 0.12f)
    val modRaw = (ripple * 0.8f + delta * 0.45f).coerceIn(0f, 1.5f)
    modulationAvg += (modRaw - modulationAvg) * (windowDtSec * 6f).coerceIn(0.04f, 0.30f)
    val modulationScore = ((modulationAvg - 0.08f) / 0.52f).coerceIn(0f, 1f)

    // 3. ZCR plausibility for voiced singing / speech (roughly 140Hz .. 3400Hz)
    val zcrScore =
      when {
        zeroCrossingRateHz < 120f -> 0.15f
        zeroCrossingRateHz <= 2_400f -> 1.0f
        zeroCrossingRateHz <= 4_200f ->
          1.0f - ((zeroCrossingRateHz - 2_400f) / 1_800f) * 0.72f
        else -> 0.15f
      }

    // 4. Suppress isolated sharp drum hits masquerading as vocal formants
    val drumPenalty = (1f - percussionSpike * 0.42f).coerceIn(0.50f, 1f)

    // Solo voice detection (a cappella intro/outro): strong formant dominance + clear ZCR + energy
    val energyGate = ((vocalBandEnergy - 0.055f) / 0.32f).coerceIn(0f, 1f)
    val soloVoiceBoost = if (flankBandEnergy < vocalBandEnergy * 0.55f && zcrScore > 0.65f) 1.25f else 1.0f

    val rawCandidate =
      (dominanceScore * 0.52f + modulationScore * 0.30f + zcrScore * 0.18f) *
        energyGate *
        zcrScore *
        drumPenalty *
        soloVoiceBoost

    val isConfident = rawCandidate > 0.34f
    val target =
      if (isConfident) {
        hangoverFrames = 14 // ~90ms phrase continuity between syllables
        rawCandidate.coerceIn(0f, 1f)
      } else if (hangoverFrames > 0) {
        hangoverFrames--
        (rawCandidate * 0.85f + activitySmoothed * 0.15f).coerceIn(0f, 1f)
      } else {
        (rawCandidate * 0.38f).coerceIn(0f, 1f)
      }

    val rate = if (target > activitySmoothed) 0.28f else 0.10f
    activitySmoothed = (activitySmoothed + (target - activitySmoothed) * rate).coerceIn(0f, 1f)
    return activitySmoothed
  }

  fun reset() {
    fastVocalEnv = 0f
    slowVocalEnv = 0f
    modulationAvg = 0f
    activitySmoothed = 0f
    hangoverFrames = 0
  }
}
