package com.sonora.system.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Motor de mejora de reproducción conservador y no destructivo.
 * Calcula parámetros de normalización inteligente, crossfade de potencia constante,
 * detección de silencios iniciales/finales y control seguro de velocidad sin alterar el archivo original.
 */
object AudioEnhancementEngine {

  const val DEFAULT_TARGET_RMS = 0.22f
  const val MIN_NORMALIZATION_GAIN = 0.35f
  const val MAX_NORMALIZATION_GAIN = 2.20f
  const val PEAK_HEADROOM = 0.94f

  const val MIN_CROSSFADE_MS = 0L
  const val MAX_CROSSFADE_MS = 12_000L

  const val MIN_PLAYBACK_SPEED = 0.5f
  const val MAX_PLAYBACK_SPEED = 2.0f

  const val DEFAULT_SILENCE_THRESHOLD = 0.004f

  data class EnhancementSettings(
    val normalizationEnabled: Boolean = false,
    val gaplessEnabled: Boolean = true,
    val crossfadeMs: Long = 0L,
    val silenceTrimEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
  ) {
    fun clamped(): EnhancementSettings =
      copy(
        crossfadeMs = crossfadeMs.coerceIn(MIN_CROSSFADE_MS, MAX_CROSSFADE_MS),
        playbackSpeed = clampPlaybackSpeed(playbackSpeed),
      )
  }

  data class SilenceBounds(
    val leadingSilenceMs: Long,
    val trailingSilenceMs: Long,
    val hasDetectableAudio: Boolean,
  )

  /**
   * Calcula una ganancia lineal conservadora tipo ReplayGain respetando el margen de pico
   * para evitar recorte o distorsión involuntaria.
   */
  fun computeNormalizationGain(
    measuredRms: Float,
    measuredPeak: Float = measuredRms * 1.8f,
    targetRms: Float = DEFAULT_TARGET_RMS,
  ): Float {
    if (!measuredRms.isFinite() || measuredRms <= 0.005f) return 1.0f
    val rawGain = targetRms / measuredRms
    val safePeak = if (measuredPeak.isFinite() && measuredPeak > 0.001f) measuredPeak else measuredRms * 1.8f
    val peakLimitedGain = PEAK_HEADROOM / safePeak
    return minOf(rawGain, peakLimitedGain).coerceIn(MIN_NORMALIZATION_GAIN, MAX_NORMALIZATION_GAIN)
  }

  /**
   * Curva de fade-in/fade-out de igual potencia (crossfade suave sin caídas de volumen en el cruce).
   * @return par (gananciaSaliente, gananciaEntrante) en [0f, 1f].
   */
  fun computeCrossfadeGains(progressRaw: Float): Pair<Float, Float> {
    val t = if (progressRaw.isFinite()) progressRaw.coerceIn(0f, 1f) else 0f
    val angle = t * (PI * 0.5)
    val fadeOut = cos(angle).toFloat().coerceIn(0f, 1f)
    val fadeIn = sin(angle).toFloat().coerceIn(0f, 1f)
    return fadeOut to fadeIn
  }

  /**
   * Calcula el factor de volumen para el tramo final de una pista cuando hay crossfade activo.
   */
  fun computeTrackEdgeGain(
    positionMs: Long,
    durationMs: Long,
    crossfadeMs: Long,
  ): Float {
    val safeCrossfade = crossfadeMs.coerceIn(MIN_CROSSFADE_MS, MAX_CROSSFADE_MS)
    if (safeCrossfade == 0L || durationMs <= safeCrossfade * 2L) return 1.0f
    if (positionMs < safeCrossfade) {
      val p = positionMs.toFloat() / safeCrossfade.toFloat()
      return sin(p.coerceIn(0f, 1f) * PI * 0.5).toFloat().coerceIn(0.05f, 1f)
    }
    val remaining = (durationMs - positionMs).coerceAtLeast(0L)
    if (remaining < safeCrossfade) {
      val p = 1f - (remaining.toFloat() / safeCrossfade.toFloat())
      return cos(p.coerceIn(0f, 1f) * PI * 0.5).toFloat().coerceIn(0.05f, 1f)
    }
    return 1.0f
  }

  /**
   * Detecta silencios iniciales y finales sobre muestras PCM mono normalizadas en [-1f, 1f]
   * sin modificar ni recortar el archivo original.
   */
  fun detectSilenceBounds(
    samples: FloatArray,
    sampleRateHz: Int,
    threshold: Float = DEFAULT_SILENCE_THRESHOLD,
  ): SilenceBounds {
    if (samples.isEmpty() || sampleRateHz <= 0) {
      return SilenceBounds(0L, 0L, hasDetectableAudio = false)
    }
    val safeThreshold = threshold.coerceIn(0.0005f, 0.1f)
    var firstActive = -1
    var lastActive = -1

    for (i in samples.indices) {
      if (abs(samples[i]) >= safeThreshold) {
        firstActive = i
        break
      }
    }
    if (firstActive == -1) {
      return SilenceBounds(0L, 0L, hasDetectableAudio = false)
    }
    for (i in samples.lastIndex downTo firstActive) {
      if (abs(samples[i]) >= safeThreshold) {
        lastActive = i
        break
      }
    }

    val leadingMs = (firstActive.toLong() * 1_000L) / sampleRateHz.toLong()
    val trailingSamples = (samples.lastIndex - lastActive).coerceAtLeast(0)
    val trailingMs = (trailingSamples.toLong() * 1_000L) / sampleRateHz.toLong()
    return SilenceBounds(
      leadingSilenceMs = leadingMs,
      trailingSilenceMs = trailingMs,
      hasDetectableAudio = true,
    )
  }

  fun computeRmsAndPeak(samples: FloatArray): Pair<Float, Float> {
    if (samples.isEmpty()) return 0f to 0f
    var sumSq = 0.0
    var peak = 0f
    for (s in samples) {
      val a = abs(s)
      if (a > peak) peak = a
      sumSq += (s * s).toDouble()
    }
    return sqrt(sumSq / samples.size).toFloat() to peak
  }

  fun clampPlaybackSpeed(speed: Float): Float =
    if (speed.isFinite()) speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED) else 1.0f

  fun nextPresetSpeed(current: Float): Float {
    val presets = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val cur = clampPlaybackSpeed(current)
    for (p in presets) {
      if (p > cur + 0.04f) return p
    }
    return presets.first()
  }
}
