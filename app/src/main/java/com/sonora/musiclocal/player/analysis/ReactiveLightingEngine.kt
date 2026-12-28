package com.sonora.musiclocal.player.analysis

import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.ReactiveLightingState
import kotlin.math.max

/**
 * Reuses the existing [MusicalFeatureState] produced by Sonora's single [AudioAnalysisEngine] to
 * drive smooth, physically-inspired reactive lighting for `EQUALIZER_3D`, `NEON_GRID`, and
 * `AURORA_FLOW`.
 *
 * Guarantees:
 * - Zero duplicate audio analyzers or threads.
 * - Zero heap allocations per frame.
 * - Independent bass / mid / high channels with controlled attack & release smoothing.
 * - Combined luminance caps below saturation (no harsh clipping or strobe flicker).
 * - Progressive decay to 0f on silence, pause, or audio session loss (no permanent glow).
 */
class ReactiveLightingEngine {
  val state = ReactiveLightingState()

  companion object {
    private const val SIGNAL_THRESHOLD = 0.025f
    private const val MAX_LUMINANCE_CAP = 0.96f
  }

  /**
   * Advances lighting state by [dtSec].
   * @param rawFeatures Snapshot from the shared [AudioAnalysisEngine].
   * @param settings Persistent MUSIC VISUALIZATION preferences.
   * @param isPlaying True only when playback is actively running.
   * @param hasAudioSession False if the active audio session was lost/invalidated.
   */
  fun step(
    dtSec: Float,
    rawFeatures: MusicalFeatureState,
    settings: MusicVisualizationSettings,
    isPlaying: Boolean,
    hasAudioSession: Boolean = true,
  ) {
    val dt = dtSec.coerceIn(0.004f, 0.05f)
    val smooth = settings.lightingSmoothing.coerceIn(
      MusicVisualizationSettings.MIN_SMOOTHING,
      MusicVisualizationSettings.MAX_SMOOTHING,
    )
    // Higher smoothing -> slower, silkier release & gentler attack (prevents harsh flicker)
    val attackRate = (16f - smooth * 9.5f).coerceIn(5.0f, 18.0f)
    val releaseRate = (7.2f - smooth * 4.8f).coerceIn(1.8f, 7.5f)
    val decayAlpha = (dt * releaseRate).coerceIn(0.03f, 0.45f)

    if (!settings.reactiveLightingEnabled || !isPlaying || !hasAudioSession) {
      state.bassGlow = decayToZero(state.bassGlow, decayAlpha)
      state.midGlow = decayToZero(state.midGlow, decayAlpha)
      state.highGlow = decayToZero(state.highGlow, decayAlpha)
      state.combinedGlow = decayToZero(state.combinedGlow, decayAlpha)
      state.peakAccent = decayToZero(state.peakAccent, decayAlpha * 1.25f)
      state.hasSignal = state.combinedGlow > 0.01f
      return
    }

    val fade = rawFeatures.endingFadeFactor.coerceIn(0f, 1f)
    val gain = settings.lightingIntensity.coerceIn(
      MusicVisualizationSettings.MIN_INTENSITY,
      MusicVisualizationSettings.MAX_INTENSITY,
    )

    val bassSignal =
      if (settings.bassResponseEnabled) {
        (max(rawFeatures.bass, rawFeatures.impact * 0.85f) * 0.82f + rawFeatures.impact * 0.28f) * fade
      } else {
        0f
      }
    val midSignal =
      if (settings.midResponseEnabled) {
        (rawFeatures.mid * 0.82f + rawFeatures.vocalActivity * 0.26f) * fade
      } else {
        0f
      }
    val highSignal =
      if (settings.highResponseEnabled) {
        rawFeatures.high * fade
      } else {
        0f
      }

    val activeEnergy = max(bassSignal, max(midSignal, highSignal))
    val hasActiveAudio = activeEnergy > SIGNAL_THRESHOLD || rawFeatures.overall > SIGNAL_THRESHOLD

    val tgtBass = (bassSignal * gain).coerceIn(0f, MAX_LUMINANCE_CAP)
    val tgtMid = (midSignal * gain).coerceIn(0f, MAX_LUMINANCE_CAP)
    val tgtHigh = (highSignal * gain).coerceIn(0f, MAX_LUMINANCE_CAP)

    // Bass hits have slightly firmer attack; highs respond swiftly with controlled damping
    state.bassGlow = smoothDir(state.bassGlow, tgtBass, dt * (attackRate * 0.95f), dt * (releaseRate * 0.88f))
    state.midGlow = smoothDir(state.midGlow, tgtMid, dt * (attackRate * 0.85f), dt * releaseRate)
    state.highGlow = smoothDir(state.highGlow, tgtHigh, dt * (attackRate * 1.15f), dt * (releaseRate * 1.18f))

    // Soft-combine enabled bands so simultaneous bass+mid+high enrich rather than clip
    val activeBands =
      (if (settings.bassResponseEnabled) 1 else 0) +
        (if (settings.midResponseEnabled) 1 else 0) +
        (if (settings.highResponseEnabled) 1 else 0)

    val tgtCombined =
      if (activeBands == 0 || !hasActiveAudio) {
        0f
      } else {
        val sum = state.bassGlow + state.midGlow + state.highGlow
        val avg = sum / activeBands.toFloat()
        val peak = max(state.bassGlow, max(state.midGlow, state.highGlow))
        // Blend average + peak so dual/triple-band energy always feels fuller than a single band
        (peak * 0.58f + avg * 0.42f + (sum * 0.08f)).coerceIn(0f, MAX_LUMINANCE_CAP)
      }

    state.combinedGlow = smoothDir(state.combinedGlow, tgtCombined, dt * attackRate, dt * releaseRate)
    val tgtAccent =
      if (hasActiveAudio && settings.bassResponseEnabled) {
        (rawFeatures.impact * gain * 0.72f * fade).coerceIn(0f, 0.85f)
      } else {
        0f
      }
    state.peakAccent = smoothDir(state.peakAccent, tgtAccent, dt * (attackRate * 1.25f), dt * (releaseRate * 1.35f))
    state.hasSignal = hasActiveAudio && state.combinedGlow > 0.01f
  }

  fun reset() {
    state.clear()
  }

  private fun smoothDir(current: Float, target: Float, attackAlpha: Float, releaseAlpha: Float): Float {
    val a = (if (target > current) attackAlpha else releaseAlpha).coerceIn(0.025f, 0.65f)
    val next = current + (target - current) * a
    return if (next < 0.002f && target == 0f) 0f else next.coerceIn(0f, MAX_LUMINANCE_CAP)
  }

  private fun decayToZero(current: Float, alpha: Float): Float {
    val next = current * (1f - alpha)
    return if (next < 0.004f) 0f else next
  }
}
