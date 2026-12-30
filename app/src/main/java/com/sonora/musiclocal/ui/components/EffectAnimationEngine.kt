package com.sonora.musiclocal.ui.components

import androidx.compose.ui.graphics.toArgb
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.ReactiveLightingState
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.player.analysis.ReactiveLightingEngine
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared animation state driver used identically by:
 * - In-app fullscreen visualizer (`EdgeMusicVisualizerOverlay`)
 * - Continuous transparent system overlay (`EffectOverlayRenderer`)
 * - Effect catalog previews (`EffectPreviewRenderer`)
 *
 * Guarantees identical speed, temporal smoothing, transition cross-fade, musical feature masking,
 * and trail evolution across all three surfaces with zero per-frame allocations.
 */
class EffectAnimationEngine {
  var phaseTimeSec: Float = 0f
    private set
  var activityAlpha: Float = 0f
    private set

  var activeEffect: VisualizerEffect = VisualizerEffect.EQUALIZER
    private set
  var previousEffect: VisualizerEffect? = null
    private set
  var effectTransitionProgress: Float = 1f
    private set

  val rawFeatures = MusicalFeatureState()
  val maskedFeatures = MusicalFeatureState()
  val smoothedBars = FloatArray(rawFeatures.segmentCount)
  val smoothedBands = FloatArray(rawFeatures.bandCount)

  // Shared reactive multi-band lighting engine (reuses rawFeatures; zero duplicate analyzers)
  private val reactiveLightingEngine = ReactiveLightingEngine()
  val lighting: ReactiveLightingState
    get() = reactiveLightingEngine.state

  // Smoothed macro feature channels for silky temporal response (no flicker)
  var smBass: Float = 0f
    private set
  var smMid: Float = 0f
    private set
  var smHigh: Float = 0f
    private set
  var smVocals: Float = 0f
    private set
  var smImpact: Float = 0f
    private set
  var smRhythm: Float = 0f
    private set
  var smMelody: Float = 0f
    private set
  var smMelodyPitch: Float = 0.5f
    private set
  var smEnergy: Float = 0f
    private set
  var smTransition: Float = 0f
    private set
  var smTempoPhase: Float = 0f
    private set
  var smOverall: Float = 0f
    private set

  // Ring buffer history for Frequency Line luminous trailing glow
  val waveTrailHistory: Array<FloatArray> = Array(TRAIL_LAYERS) { FloatArray(TRAIL_SAMPLES) }
  var waveTrailHead: Int = 0
    private set
  private var trailTimerSec: Float = 0f

  // Dynamic audio-correlated redistribution for 3D Equalizer pillars (avoids static fixed slots)
  var pillarBandPhase: Float = 0f
    private set
  var pillarImpactFocus: Float = 0.5f
    private set
  var pillarSpreadOffset: Float = 0f
    private set
  var pillarSecondaryBoost: Float = 0f
    private set
  private var lastImpactPeak: Float = 0f
  private var impactDirection: Float = 1f

  // Source-driven adaptive "Arcoíris Musical" state (zero hardcoded RGB, zero independent clock drift)
  private val sourceSwatches = IntArray(MAX_SOURCE_SWATCHES)
  var sourceSwatchCount: Int = 0
    private set
  var musicalColorPosition: Float = 0f
    private set
  var rainbowPrimaryArgb: Int = 0
    private set
  var rainbowSecondaryArgb: Int = 0
    private set
  var rainbowAccentArgb: Int = 0
    private set
  var rainbowGlowArgb: Int = 0
    private set

  // Continuous audio-reactive ocean wave propagation state for 3D Equalizer ("Ola de mar")
  private val oceanWaveBuffer = FloatArray(OCEAN_WAVE_SAMPLES)
  private var oceanWaveHead: Int = 0
  private var oceanWaveTimerSec: Float = 0f
  var oceanWavePhase: Float = 0f
    private set
  var oceanWaveCrest: Float = 0f
    private set
  var oceanWaveChop: Float = 0f
    private set
  var oceanWaveBlend: Float = 0f
    private set

  companion object {
    const val TRAIL_LAYERS = 4
    const val TRAIL_SAMPLES = 36
    const val PILLAR_GROUP_COUNT = 16
    const val OCEAN_WAVE_SAMPLES = 24
    const val MAX_SOURCE_SWATCHES = 6

    /**
     * Smoothly samples strictly within [palette] (indices `0 until count`) using cosine ease.
     * Never introduces colors outside the extracted source palette.
     */
    fun sampleFromPalette(palette: IntArray, count: Int, positionRaw: Float): Int {
      val safeCount = count.coerceIn(0, palette.size)
      if (safeCount == 0) return 0
      if (safeCount == 1) return palette[0]
      val wrapped = ((positionRaw % 1f) + 1f) % 1f
      val scaled = wrapped * safeCount
      val idx0 = scaled.toInt().coerceIn(0, safeCount - 1)
      val idx1 = (idx0 + 1) % safeCount
      val frac = (scaled - idx0).coerceIn(0f, 1f)
      val smooth = ((1.0 - cos(frac * PI)) * 0.5).toFloat()
      return blendRgb(palette[idx0], palette[idx1], smooth)
    }

    fun blendRgb(a: Int, b: Int, tRaw: Float): Int {
      val t = if (tRaw.isFinite()) tRaw.coerceIn(0f, 1f) else 0f
      val rA = (a ushr 16) and 0xFF
      val gA = (a ushr 8) and 0xFF
      val bA = a and 0xFF
      val rB = (b ushr 16) and 0xFF
      val gB = (b ushr 8) and 0xFF
      val bB = b and 0xFF
      val r = (rA + (rB - rA) * t).roundToInt().coerceIn(0, 255)
      val g = (gA + (gB - gA) * t).roundToInt().coerceIn(0, 255)
      val bl = (bA + (bB - bA) * t).roundToInt().coerceIn(0, 255)
      return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }
  }

  /**
   * Computes a dynamic, audio-correlated band index in [0, bandCount) for a given pillar slot
   * so GRAVES, MEDIOS, AGUDOS and intermediate/additional pillars rotate and redistribute energy
   * organically with real music rather than staying permanently tied to fixed positions.
   */
  fun dynamicPillarBandIndex(pillarIndex: Int, pillarCount: Int, edgeSeed: Int = 0): Int {
    val safeCount = pillarCount.coerceAtLeast(1)
    val bandCount = smoothedBands.size.coerceAtLeast(1)
    val normPos = pillarIndex.toFloat() / safeCount.toFloat()
    val shift = pillarBandPhase + edgeSeed * 0.27f + pillarSpreadOffset * kotlin.math.sin((normPos * Math.PI * 2.0)).toFloat() * 0.22f
    val wrapped = ((normPos + shift) % 1f + 1f) % 1f
    val idx = (wrapped * bandCount).toInt().coerceIn(0, bandCount - 1)
    return idx
  }

  /**
   * Returns audio-correlated normalized energy for a 3D Equalizer pillar, combining its dynamically
   * assigned frequency band with GRAVES (bass/impact), MEDIOS (mid/vocals), and AGUDOS (high/melody)
   * participation across both primary and intermediate/additional pillars.
   */
  fun dynamicPillarEnergy(pillarIndex: Int, pillarCount: Int, edgeSeed: Int = 0): Float {
    val bandIdx = dynamicPillarBandIndex(pillarIndex, pillarCount, edgeSeed)
    val bandEnergy = smoothedBands[bandIdx]
    val normPos = pillarIndex.toFloat() / (pillarCount - 1).coerceAtLeast(1).toFloat()
    val focusDist = kotlin.math.abs(normPos - pillarImpactFocus)
    val impactWindow = (1f - focusDist * 2.6f).coerceIn(0f, 1f)
    val bassImpact = smImpact * impactWindow * 0.42f + smBass * (1f - normPos) * 0.14f
    val midMotion = smMid * 0.20f + smVocals * 0.12f
    val highSpark = smHigh * (0.5f + 0.5f * kotlin.math.sin((pillarBandPhase * 6.28318f + pillarIndex * 0.9f).toDouble()).toFloat()) * 0.16f
    // Intermediate / additional pillars participate dynamically instead of staying passive
    val isExtraPillar = (pillarIndex % 2 == 1)
    val extraParticipation = if (isExtraPillar) pillarSecondaryBoost * 0.24f else 0f
    val combined = bandEnergy * 0.68f + bassImpact + midMotion + highSpark + extraParticipation
    return if (combined.isFinite()) combined.coerceIn(0f, 1f) else 0f
  }

  /**
   * Returns normalized category position (0 = GRAVES, 0.5 = MEDIOS, 1 = AGUDOS) for reactive
   * pillar lighting so illumination tracks the moving frequency band assignment accurately.
   */
  fun dynamicPillarBandCategoryPos(pillarIndex: Int, pillarCount: Int, edgeSeed: Int = 0): Float {
    val bandIdx = dynamicPillarBandIndex(pillarIndex, pillarCount, edgeSeed)
    val denom = (smoothedBands.size - 1).coerceAtLeast(1).toFloat()
    val pos = bandIdx.toFloat() / denom
    return if (pos.isFinite()) pos.coerceIn(0f, 1f) else 0.5f
  }

  /**
   * Computes a continuously propagating, audio-reactive wave energy for a 3D Equalizer pillar
   * in **Ola de mar** mode. Combines a delayed sample from the live audio impulse ring buffer
   * (real propagation between pillars) with harmonic swells scaled by audio intensity.
   */
  fun oceanWaveEnergy(pillarIndex: Int, pillarCount: Int, edgeSeed: Int = 0): Float {
    val denom = (pillarCount - 1).coerceAtLeast(1).toFloat()
    val normPos = (pillarIndex.toFloat() / denom).coerceIn(0f, 1f)

    // Linearly interpolated delayed sample traveling along pillar indices
    val maxDelay = (OCEAN_WAVE_SAMPLES - 2).toFloat()
    val delay = (normPos * maxDelay * 0.72f + (edgeSeed * 1.4f)) % maxDelay
    val idxFloor = delay.toInt()
    val frac = delay - idxFloor
    val slot0 = ((oceanWaveHead - idxFloor) % OCEAN_WAVE_SAMPLES + OCEAN_WAVE_SAMPLES) % OCEAN_WAVE_SAMPLES
    val slot1 = ((slot0 - 1) % OCEAN_WAVE_SAMPLES + OCEAN_WAVE_SAMPLES) % OCEAN_WAVE_SAMPLES
    val propagated = oceanWaveBuffer[slot0] * (1f - frac) + oceanWaveBuffer[slot1] * frac

    // Smooth dual-harmonic ocean swell modulated strictly by acoustic energy
    val swellWave =
      sin((oceanWavePhase - normPos * (PI * 2.7) + edgeSeed * 0.9).toDouble()).toFloat() * 0.5f + 0.5f
    val rippleWave =
      sin((oceanWavePhase * 1.72 - normPos * (PI * 5.1) - edgeSeed * 0.65).toDouble()).toFloat() * 0.5f + 0.5f
    val swell = swellWave * oceanWaveCrest
    val ripple = rippleWave * oceanWaveChop
    val direct = dynamicPillarEnergy(pillarIndex, pillarCount, edgeSeed)

    val combined = propagated * 0.50f + swell * 0.34f + ripple * 0.18f + direct * 0.16f
    return if (combined.isFinite()) combined.coerceIn(0f, 1f) else 0f
  }

  /**
   * Returns pillar energy smoothly blended between **Normal** and **Ola de mar** modes
   * so switching animation modes never causes sudden jumps or resets color state.
   */
  fun pillarEnergyForMode(pillarIndex: Int, pillarCount: Int, edgeSeed: Int = 0): Float {
    val blend = oceanWaveBlend.coerceIn(0f, 1f)
    if (blend <= 0.001f) return dynamicPillarEnergy(pillarIndex, pillarCount, edgeSeed)
    if (blend >= 0.999f) return oceanWaveEnergy(pillarIndex, pillarCount, edgeSeed)
    val normalE = dynamicPillarEnergy(pillarIndex, pillarCount, edgeSeed)
    val waveE = oceanWaveEnergy(pillarIndex, pillarCount, edgeSeed)
    return (normalE + (waveE - normalE) * blend).coerceIn(0f, 1f)
  }

  fun setEffect(next: VisualizerEffect, snapImmediately: Boolean = false) {
    if (next == activeEffect) return
    if (snapImmediately) {
      activeEffect = next
      previousEffect = null
      effectTransitionProgress = 1f
    } else {
      previousEffect = activeEffect
      activeEffect = next
      effectTransitionProgress = 0f
    }
  }

  /**
   * Registers the real colors extracted from the current media source (album artwork or video frame)
   * without allocating heap arrays per frame.
   */
  fun setSourcePalette(palette: EdgeVisualPalette, snapIfEmpty: Boolean = true) {
    val colors = palette.resolvedSwatches()
    val count = minOf(colors.size, MAX_SOURCE_SWATCHES)
    if (count == 0) return
    var changed = count != sourceSwatchCount
    for (i in 0 until count) {
      val argb = colors[i].toArgb()
      if (sourceSwatches[i] != argb) {
        sourceSwatches[i] = argb
        changed = true
      }
    }
    val wasEmpty = sourceSwatchCount == 0
    sourceSwatchCount = count
    if (snapIfEmpty && wasEmpty && changed) {
      snapRainbowToSource()
    }
  }

  fun setSourcePaletteArgb(primaryArgb: Int, secondaryArgb: Int, accentArgb: Int, glowArgb: Int) {
    val wasEmpty = sourceSwatchCount == 0
    sourceSwatches[0] = primaryArgb
    sourceSwatches[1] = secondaryArgb
    sourceSwatches[2] = accentArgb
    sourceSwatches[3] = glowArgb
    sourceSwatchCount = 4
    if (wasEmpty) {
      snapRainbowToSource()
    }
  }

  fun sourceSwatchAt(index: Int): Int =
    if (index in 0 until sourceSwatchCount) sourceSwatches[index] else 0

  private fun snapRainbowToSource() {
    if (sourceSwatchCount <= 0) return
    rainbowPrimaryArgb = sampleFromPalette(sourceSwatches, sourceSwatchCount, musicalColorPosition)
    rainbowSecondaryArgb = sampleFromPalette(sourceSwatches, sourceSwatchCount, musicalColorPosition + 0.25f)
    rainbowAccentArgb = sampleFromPalette(sourceSwatches, sourceSwatchCount, musicalColorPosition + 0.50f)
    rainbowGlowArgb = sampleFromPalette(sourceSwatches, sourceSwatchCount, musicalColorPosition + 0.75f)
  }

  fun step(
    dtSecRaw: Float,
    isPlaying: Boolean,
    config: EffectConfiguration,
    readRawFeatures: ((MusicalFeatureState) -> Unit)? = null,
    isPreviewFallbackWhenPaused: Boolean = false,
    lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
    hasAudioSession: Boolean = true,
  ) {
    val dt = dtSecRaw.coerceIn(0.004f, 0.05f)
    val speedScale = config.speedMultiplier.coerceIn(0.5f, 1.7f)
    val tempoBoost =
      if (config.isEnabled(com.sonora.musiclocal.domain.model.MusicalFeature.TEMPO) && isPlaying) {
        (rawFeatures.tempoBpm / 120f).coerceIn(0.75f, 1.45f)
      } else {
        1.0f
      }
    phaseTimeSec += dt * speedScale * tempoBoost

    // Smooth cross-fade between old and new effect so switching never flickers or disappears
    if (effectTransitionProgress < 1f) {
      effectTransitionProgress = (effectTransitionProgress + dt * 4.2f).coerceAtMost(1f)
      if (effectTransitionProgress >= 1f) {
        previousEffect = null
      }
    }

    val effectivePlaying = isPlaying && hasAudioSession
    if (effectivePlaying && readRawFeatures != null) {
      readRawFeatures(rawFeatures)
      rawFeatures.applyConfigurationInto(maskedFeatures, config)
    } else if (isPreviewFallbackWhenPaused) {
      // Gentle deterministic preview motion when paused so users can still evaluate effect geometry
      // strictly modulated by their chosen feature toggles (0 motion if all features disabled).
      populatePausedPreviewFeatures(config)
    } else {
      rawFeatures.clear()
      maskedFeatures.clear()
    }

    // Advance reactive multi-band lighting from the exact same audio snapshot (zero extra analysis)
    val lightingPlaying = effectivePlaying || isPreviewFallbackWhenPaused
    reactiveLightingEngine.step(
      dtSec = dt,
      rawFeatures = rawFeatures,
      settings = lightingSettings,
      isPlaying = lightingPlaying,
      hasAudioSession = hasAudioSession || isPreviewFallbackWhenPaused,
    )

    val barRate = (dt * 14f).coerceIn(0.10f, 0.55f)
    for (i in smoothedBars.indices) {
      val tgt = maskedFeatures.segments[i]
      smoothedBars[i] += (tgt - smoothedBars[i]) * barRate
    }
    for (i in smoothedBands.indices) {
      val tgt = maskedFeatures.bands[i]
      smoothedBands[i] += (tgt - smoothedBands[i]) * barRate
    }

    // Smooth macro acoustic channels with faster attack than decay
    smBass = smoothDir(smBass, maskedFeatures.bass, dt * 16f, dt * 5.5f)
    smMid = smoothDir(smMid, maskedFeatures.mid, dt * 15f, dt * 5.5f)
    smHigh = smoothDir(smHigh, maskedFeatures.high, dt * 18f, dt * 6.5f)
    smVocals = smoothDir(smVocals, maskedFeatures.vocalActivity, dt * 13f, dt * 4.8f)
    smImpact = smoothDir(smImpact, maskedFeatures.impact, dt * 24f, dt * 6.8f)
    smRhythm = smoothDir(smRhythm, maskedFeatures.rhythm, dt * 14f, dt * 5.0f)
    smMelody = smoothDir(smMelody, maskedFeatures.melody, dt * 12f, dt * 4.5f)
    smMelodyPitch += (maskedFeatures.melodyPitchNorm - smMelodyPitch) * (dt * 8f).coerceIn(0.04f, 0.35f)
    smEnergy = smoothDir(smEnergy, maskedFeatures.energy, dt * 10f, dt * 3.8f)
    smTransition = smoothDir(smTransition, maskedFeatures.transition, dt * 15f, dt * 3.2f)
    smTempoPhase = maskedFeatures.tempoPhase
    smOverall = smoothDir(smOverall, maskedFeatures.overall, dt * 14f, dt * 4.8f)

    // Advance dynamic 3D Equalizer pillar redistribution strictly correlated to audio energy
    if (effectivePlaying || isPreviewFallbackWhenPaused) {
      val flowRate = (0.045f + smRhythm * 0.16f + smTransition * 0.28f + smEnergy * 0.10f) * speedScale
      pillarBandPhase = (pillarBandPhase + dt * flowRate * impactDirection) % 1f
      if (pillarBandPhase < 0f) pillarBandPhase += 1f

      // On distinct beat/impact spikes, redirect bass impact focus across different pillar zones
      // using a golden-ratio step so impacts cover all pillars without repetitive 2-beat loops.
      if (smImpact > 0.42f && smImpact > lastImpactPeak + 0.06f) {
        val step = 0.381966f + smMelodyPitch * 0.21f + smBass * 0.13f
        pillarImpactFocus = (pillarImpactFocus + step) % 1f
        if (smTransition > 0.30f) impactDirection = -impactDirection
      }
      lastImpactPeak = lastImpactPeak * (1f - (dt * 4.5f).coerceIn(0.02f, 0.5f)) + smImpact * (dt * 4.5f).coerceIn(0.02f, 0.5f)
      pillarSpreadOffset = smoothDir(pillarSpreadOffset, (smMid * 0.65f + smHigh * 0.55f + smTransition * 0.45f).coerceIn(0f, 1f), dt * 8f, dt * 3.2f)
      pillarSecondaryBoost = smoothDir(pillarSecondaryBoost, (smEnergy * 0.55f + smRhythm * 0.45f + smMelody * 0.35f).coerceIn(0f, 1f), dt * 10f, dt * 4.0f)
    } else {
      pillarSecondaryBoost = smoothDir(pillarSecondaryBoost, 0f, dt * 8f, dt * 4f)
    }

    // Advance smooth blend between 3D Equalizer Normal (0) and Ola de mar (1) independently of color
    val targetWaveBlend =
      if (config.equalizer3DAnimationMode == Equalizer3DAnimationMode.OCEAN_WAVE) 1f else 0f
    oceanWaveBlend += (targetWaveBlend - oceanWaveBlend) * (dt * 4.5f).coerceIn(0.04f, 0.40f)
    if (kotlin.math.abs(targetWaveBlend - oceanWaveBlend) < 0.002f) {
      oceanWaveBlend = targetWaveBlend
    }

    // Advance audio-driven ocean wave propagation strictly from analyzed audio (no blind loop when silent)
    if (effectivePlaying || isPreviewFallbackWhenPaused) {
      val waveSpeed =
        (smRhythm * 1.45f + smEnergy * 1.15f + smBass * 0.85f + smImpact * 0.70f) * speedScale
      oceanWavePhase = (oceanWavePhase + dt * waveSpeed) % (PI * 20.0).toFloat()
      val targetCrest =
        (smBass * 0.42f + smOverall * 0.36f + smEnergy * 0.34f + smImpact * 0.36f).coerceIn(0f, 1f)
      val targetChop =
        (smMid * 0.38f + smHigh * 0.46f + smMelody * 0.34f + smVocals * 0.22f).coerceIn(0f, 1f)
      oceanWaveCrest = smoothDir(oceanWaveCrest, targetCrest, dt * 10f, dt * 3.8f)
      oceanWaveChop = smoothDir(oceanWaveChop, targetChop, dt * 12f, dt * 4.5f)
    } else {
      oceanWaveCrest = smoothDir(oceanWaveCrest, 0f, dt * 6f, dt * 3.2f)
      oceanWaveChop = smoothDir(oceanWaveChop, 0f, dt * 6f, dt * 3.5f)
    }

    oceanWaveTimerSec += dt
    if (oceanWaveTimerSec >= 0.022f) {
      oceanWaveTimerSec = 0f
      oceanWaveHead = (oceanWaveHead + 1) % OCEAN_WAVE_SAMPLES
      val impulse =
        if (effectivePlaying || isPreviewFallbackWhenPaused) {
          (smBass * 0.40f + smImpact * 0.38f + smMid * 0.24f + smOverall * 0.24f + smEnergy * 0.18f)
            .coerceIn(0f, 1f)
        } else {
          0f
        }
      oceanWaveBuffer[oceanWaveHead] = impulse
    }

    // Advance adaptive "Arcoíris Musical" strictly within the extracted visual source palette.
    // Freezes completely during silence/pause; never injects arbitrary RGB colors or full spectrum.
    if (sourceSwatchCount > 0 && (effectivePlaying || isPreviewFallbackWhenPaused)) {
      val audioDrive =
        smBass * 0.20f + smMid * 0.22f + smHigh * 0.18f + smMelody * 0.30f +
          smRhythm * 0.24f + smImpact * 0.38f + smTransition * 0.45f + smEnergy * 0.18f
      if (audioDrive > 0.01f) {
        musicalColorPosition =
          ((musicalColorPosition + dt * audioDrive * 0.44f * speedScale) % 1f + 1f) % 1f
      }
      val pitchBias = (smMelodyPitch - 0.5f) * 0.16f
      val targetPos = ((musicalColorPosition + pitchBias) % 1f + 1f) % 1f
      val spread = if (sourceSwatchCount >= 3) 1f / sourceSwatchCount.toFloat() else 0.34f
      val pTarget = sampleFromPalette(sourceSwatches, sourceSwatchCount, targetPos)
      val sTarget = sampleFromPalette(sourceSwatches, sourceSwatchCount, targetPos + spread)
      val aTarget = sampleFromPalette(sourceSwatches, sourceSwatchCount, targetPos + spread * 2f)
      val glowOffset = spread * (0.5f + smHigh * 0.5f)
      val gTarget = sampleFromPalette(sourceSwatches, sourceSwatchCount, targetPos + glowOffset)
      val colorRate = (dt * (4.2f + smTransition * 3.8f)).coerceIn(0.03f, 0.26f)
      rainbowPrimaryArgb = blendRgb(rainbowPrimaryArgb, pTarget, colorRate)
      rainbowSecondaryArgb = blendRgb(rainbowSecondaryArgb, sTarget, colorRate)
      rainbowAccentArgb = blendRgb(rainbowAccentArgb, aTarget, colorRate)
      rainbowGlowArgb = blendRgb(rainbowGlowArgb, gTarget, colorRate)
    }

    val targetAlpha =
      when {
        isPlaying -> (0.28f + maskedFeatures.endingFadeFactor * 0.72f).coerceIn(0.18f, 1.0f)
        isPreviewFallbackWhenPaused -> 0.92f
        else -> 0.14f
      }
    val alphaRate = if (targetAlpha > activityAlpha) dt * 4.5f else dt * 2.8f
    activityAlpha += (targetAlpha - activityAlpha) * alphaRate.coerceIn(0.04f, 0.35f)

    // Sample traveling wave trail history roughly every ~28ms for smooth Frequency Line glow
    trailTimerSec += dt
    if (trailTimerSec >= 0.028f) {
      trailTimerSec = 0f
      waveTrailHead = (waveTrailHead + 1) % TRAIL_LAYERS
      val dst = waveTrailHistory[waveTrailHead]
      val t = phaseTimeSec
      for (i in 0 until TRAIL_SAMPLES) {
        val frac = i.toFloat() / TRAIL_SAMPLES
        val bIdx = (i * smoothedBands.size) / TRAIL_SAMPLES
        val bandE = smoothedBands[bIdx.coerceIn(0, smoothedBands.lastIndex)]
        val wave =
          (kotlin.math.sin((frac * 18.0 - t * 4.4).toDouble()).toFloat() * 0.5f + 0.5f) * 0.6f +
            (kotlin.math.cos((frac * 31.0 + t * 2.7).toDouble()).toFloat() * 0.5f + 0.5f) * 0.4f
        dst[i] =
          (bandE * 0.52f + smOverall * 0.24f + smVocals * 0.22f + smImpact * 0.18f) *
            (0.45f + wave * 0.55f)
      }
    }
  }

  private fun populatePausedPreviewFeatures(config: EffectConfiguration) {
    val t = phaseTimeSec
    val s = { f: Double -> (kotlin.math.sin(f).toFloat() * 0.5f + 0.5f) }
    rawFeatures.bass = 0.28f + s(t * 2.1) * 0.44f
    rawFeatures.mid = 0.26f + s(t * 2.7 + 1.1) * 0.38f
    rawFeatures.high = 0.22f + s(t * 3.5 + 2.3) * 0.40f
    rawFeatures.vocalActivity = 0.20f + s(t * 1.9 + 0.6) * 0.50f
    rawFeatures.impact = kotlin.math.max(0f, kotlin.math.sin(t * 4.2).toFloat()).let { it * it * it * 0.85f }
    rawFeatures.rhythm = 0.32f + s(t * 4.2) * 0.42f
    rawFeatures.tempoBpm = 118f
    rawFeatures.tempoPhase = (t * 1.96f) % 1f
    rawFeatures.melody = 0.30f + s(t * 1.6 + 1.8) * 0.40f
    rawFeatures.melodyPitchNorm = 0.35f + s(t * 1.1) * 0.35f
    rawFeatures.energy = 0.42f + s(t * 0.9) * 0.26f
    rawFeatures.transition = kotlin.math.max(0f, kotlin.math.sin(t * 0.85).toFloat()).let { it * it * 0.38f }
    rawFeatures.endingFadeFactor = 1f

    for (i in rawFeatures.bands.indices) {
      val ph = i * 0.55
      rawFeatures.bands[i] = (0.24f + s(t * 2.4 + ph) * 0.52f)
    }
    for (i in rawFeatures.segments.indices) {
      val ph = i * 0.42
      rawFeatures.segments[i] = (0.26f + s(t * 2.8 + ph) * 0.48f)
    }
    rawFeatures.applyConfigurationInto(maskedFeatures, config)
  }

  private fun smoothDir(current: Float, target: Float, attackAlpha: Float, releaseAlpha: Float): Float {
    val a = (if (target > current) attackAlpha else releaseAlpha).coerceIn(0.03f, 0.72f)
    return (current + (target - current) * a).coerceIn(0f, 1f)
  }
}
