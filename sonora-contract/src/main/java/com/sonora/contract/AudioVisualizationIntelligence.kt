package com.sonora.contract

import kotlin.math.abs

/**
 * Segmentos estructurales aproximados estimados a partir de señales acústicas locales.
 * Se presentan explícitamente como estimaciones algorítmicas, no identificaciones infalibles.
 */
enum class EstimatedMusicSegment(val code: Int, val label: String) {
  UNKNOWN(0, "Indeterminado"),
  INTRO(1, "Intro"),
  VERSE(2, "Verso"),
  CHORUS(3, "Coro"),
  BRIDGE(4, "Puente"),
  OUTRO(5, "Final");

  companion object {
    fun fromCode(code: Int): EstimatedMusicSegment =
      entries.firstOrNull { it.code == code } ?: UNKNOWN
  }
}

/**
 * Motor compartido de inteligencia para visualizadores (cero asignaciones por fotograma).
 * Reutilizado por Sonora System y Sonora para evitar duplicar análisis entre módulos.
 *
 * Detecta:
 * - Regularidad de patrones rítmicos repetitivos.
 * - Cambios bruscos de intensidad y transiciones musicales.
 * - Envolvente de anticipación hacia el próximo pulso/beat.
 * - Patrones recurrentes en graves, medios y agudos.
 * - Segmento aproximado de la pieza (intro / verso / coro / puente / final).
 */
class AudioVisualizationIntelligence {

  private val rhythmHistory = FloatArray(HISTORY_SIZE)
  private val bassHistory = FloatArray(BAND_HISTORY_SIZE)
  private val midHistory = FloatArray(BAND_HISTORY_SIZE)
  private val highHistory = FloatArray(BAND_HISTORY_SIZE)
  private var historyHead = 0
  private var historyFilled = 0
  private var bandHead = 0
  private var bandFilled = 0

  private var shortEnergy = 0f
  private var baselineEnergy = 0f
  private var peakEnergySeen = 0.25f
  private var prevBeatTriggered = false
  private var elapsedSec = 0f
  private var activeSec = 0f
  private var silenceSec = 0f

  var rhythmPatternScore: Float = 0f
    private set
  var intensityDelta: Float = 0f
    private set
  var transitionStrength: Float = 0f
    private set
  var beatAnticipation: Float = 0f
    private set
  var bassPatternScore: Float = 0f
    private set
  var midPatternScore: Float = 0f
    private set
  var highPatternScore: Float = 0f
    private set
  var isSilent: Boolean = true
    private set
  var estimatedSegment: EstimatedMusicSegment = EstimatedMusicSegment.UNKNOWN
    private set

  fun update(
    bass: Float,
    mid: Float,
    high: Float,
    energy: Float,
    vocalActivity: Float,
    impact: Float,
    tempoPhase: Float,
    dtSecRaw: Float,
    positionMs: Long = -1L,
    durationMs: Long = -1L,
  ) {
    val dt = dtSecRaw.coerceIn(0.002f, 0.25f)
    elapsedSec += dt

    val b = bass.coerceIn(0f, 1f)
    val m = mid.coerceIn(0f, 1f)
    val h = high.coerceIn(0f, 1f)
    val e = energy.coerceIn(0f, 1f)
    val v = vocalActivity.coerceIn(0f, 1f)
    val imp = impact.coerceIn(0f, 1f)

    // Detección de silencio sin ruido espurio
    if (e < SILENCE_THRESHOLD && imp < 0.08f) {
      silenceSec += dt
      isSilent = silenceSec >= 0.45f
    } else {
      silenceSec = 0f
      isSilent = false
      activeSec += dt
    }

    // Seguimiento de energía corta vs base para detectar cambios bruscos de intensidad
    val shortAlpha = (dt * 4.5f).coerceIn(0.04f, 0.55f)
    val baseAlpha = (dt * 0.42f).coerceIn(0.006f, 0.12f)
    shortEnergy += (e - shortEnergy) * shortAlpha
    baselineEnergy += (e - baselineEnergy) * baseAlpha
    if (e > peakEnergySeen) {
      peakEnergySeen = e
    } else {
      peakEnergySeen = (peakEnergySeen - dt * 0.01f).coerceAtLeast(0.25f)
    }

    val rawDelta = shortEnergy - baselineEnergy
    intensityDelta = (rawDelta * 2.4f).coerceIn(-1f, 1f)
    val absJump = abs(rawDelta)
    val targetTransition =
      if (absJump > 0.10f && maxOf(shortEnergy, baselineEnergy) > 0.10f) {
        ((absJump - 0.10f) * 3.1f).coerceIn(0f, 1f)
      } else {
        0f
      }
    val trAlpha = if (targetTransition > transitionStrength) 0.42f else (dt * 2.5f).coerceIn(0.06f, 0.35f)
    transitionStrength = (transitionStrength + (targetTransition - transitionStrength) * trAlpha).coerceIn(0f, 1f)

    // Historial circular para patrones rítmicos y de bandas (cero asignaciones)
    val rhythmSample = (imp * 0.65f + b * 0.35f).coerceIn(0f, 1f)
    rhythmHistory[historyHead] = rhythmSample
    historyHead = (historyHead + 1) % HISTORY_SIZE
    if (historyFilled < HISTORY_SIZE) historyFilled++

    bassHistory[bandHead] = b
    midHistory[bandHead] = m
    highHistory[bandHead] = h
    bandHead = (bandHead + 1) % BAND_HISTORY_SIZE
    if (bandFilled < BAND_HISTORY_SIZE) bandFilled++

    rhythmPatternScore =
      if (isSilent || historyFilled < 16) {
        rhythmPatternScore * 0.90f
      } else {
        val periodic = computeMaxPeriodicity(rhythmHistory, historyHead, historyFilled)
        (rhythmPatternScore * 0.80f + periodic * 0.20f).coerceIn(0f, 1f)
      }

    if (bandFilled >= 12 && !isSilent) {
      bassPatternScore = smooth(bassPatternScore, computeBandPatternScore(bassHistory, bandHead, bandFilled), 0.18f)
      midPatternScore = smooth(midPatternScore, computeBandPatternScore(midHistory, bandHead, bandFilled), 0.18f)
      highPatternScore = smooth(highPatternScore, computeBandPatternScore(highHistory, bandHead, bandFilled), 0.18f)
    } else if (isSilent) {
      bassPatternScore *= 0.92f
      midPatternScore *= 0.92f
      highPatternScore *= 0.92f
    }

    // Anticipación hacia el siguiente pulso (crece cuando la fase se acerca a 1.0 y existe patrón rítmico)
    val phase = ((tempoPhase % 1f) + 1f) % 1f
    val ramp = if (phase > 0.65f) ((phase - 0.65f) / 0.35f) else 0f
    val beatNow = imp > 0.45f
    val hitBoost = if (beatNow && !prevBeatTriggered) 0.35f else 0f
    prevBeatTriggered = beatNow
    val targetAnticipation =
      if (isSilent) 0f
      else (ramp * (0.45f + rhythmPatternScore * 0.55f) + hitBoost).coerceIn(0f, 1f)
    beatAnticipation = smooth(beatAnticipation, targetAnticipation, 0.34f)

    // Estimación aproximada del segmento musical (solo heurística acústica local)
    estimatedSegment =
      estimateSegment(
        shortEnergy = shortEnergy,
        baselineEnergy = baselineEnergy,
        peakEnergy = peakEnergySeen,
        vocalActivity = v,
        activeSec = activeSec,
        isSilent = isSilent,
        positionMs = positionMs,
        durationMs = durationMs,
      )
  }

  private fun estimateSegment(
    shortEnergy: Float,
    baselineEnergy: Float,
    peakEnergy: Float,
    vocalActivity: Float,
    activeSec: Float,
    isSilent: Boolean,
    positionMs: Long,
    durationMs: Long,
  ): EstimatedMusicSegment {
    if (isSilent && activeSec < 1f) return EstimatedMusicSegment.UNKNOWN
    val hasTimeline = durationMs > 20_000L && positionMs >= 0L
    val progress = if (hasTimeline) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else -1f
    val energyRatio = (shortEnergy / peakEnergy.coerceAtLeast(0.20f)).coerceIn(0f, 1.5f)

    return when {
      hasTimeline && progress >= 0.88f && shortEnergy < baselineEnergy * 0.88f -> EstimatedMusicSegment.OUTRO
      (hasTimeline && progress <= 0.12f) || (activeSec < 12f && energyRatio < 0.72f) -> EstimatedMusicSegment.INTRO
      energyRatio >= 0.72f && shortEnergy >= baselineEnergy * 1.04f -> EstimatedMusicSegment.CHORUS
      hasTimeline && progress in 0.58f..0.76f && abs(shortEnergy - baselineEnergy) > 0.12f && vocalActivity < 0.35f ->
        EstimatedMusicSegment.BRIDGE
      activeSec >= 10f -> EstimatedMusicSegment.VERSE
      else -> EstimatedMusicSegment.UNKNOWN
    }
  }

  /**
   * Autocorrelación normalizada ligera sobre lags típicos para detectar repetición rítmica.
   */
  private fun computeMaxPeriodicity(buf: FloatArray, head: Int, count: Int): Float {
    val size = buf.size
    var best = 0f
    var mean = 0f
    for (i in 0 until count) mean += buf[i]
    mean /= count.coerceAtLeast(1)

    val maxLag = minOf(count / 2, 20)
    var lag = 4
    while (lag <= maxLag) {
      var num = 0f
      var den = 0f
      val samples = count - lag
      for (k in 0 until samples) {
        val i0 = (head - 1 - k + size) % size
        val i1 = (head - 1 - k - lag + size) % size
        val a = buf[i0] - mean
        val b = buf[i1] - mean
        num += a * b
        den += a * a
      }
      if (den > 0.002f) {
        val corr = (num / den).coerceIn(0f, 1f)
        if (corr > best) best = corr
      }
      lag += 2
    }
    return best
  }

  private fun computeBandPatternScore(buf: FloatArray, head: Int, count: Int): Float {
    val size = buf.size
    val half = count / 2
    var sim = 0f
    for (i in 0 until half) {
      val a = buf[(head - 1 - i + size) % size]
      val b = buf[(head - 1 - i - half + size) % size]
      val diff = abs(a - b)
      sim += (1f - diff).coerceIn(0f, 1f)
    }
    val avg = sim / half.coerceAtLeast(1)
    // Pondera por actividad real para no marcar silencio plano como "patrón"
    var energy = 0f
    for (i in 0 until count) energy += buf[(head - 1 - i + size) % size]
    val meanE = energy / count.coerceAtLeast(1)
    val gate = (meanE / 0.14f).coerceIn(0f, 1f)
    return (avg * gate).coerceIn(0f, 1f)
  }

  private fun smooth(current: Float, target: Float, alpha: Float): Float =
    (current + (target - current) * alpha).coerceIn(0f, 1f)

  fun writeToSnapshotV2(out: FloatArray) {
    if (out.size < SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE) return
    out[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM_PATTERN] = rhythmPatternScore
    out[SonoraSystemContract.SNAPSHOT_IDX_INTENSITY_DELTA] = intensityDelta
    out[SonoraSystemContract.SNAPSHOT_IDX_ANTICIPATION] = beatAnticipation
    out[SonoraSystemContract.SNAPSHOT_IDX_BASS_PATTERN] = bassPatternScore
    out[SonoraSystemContract.SNAPSHOT_IDX_MID_PATTERN] = midPatternScore
    out[SonoraSystemContract.SNAPSHOT_IDX_HIGH_PATTERN] = highPatternScore
    out[SonoraSystemContract.SNAPSHOT_IDX_SEGMENT_CODE] = estimatedSegment.code.toFloat()
    out[SonoraSystemContract.SNAPSHOT_IDX_IS_SILENT] = if (isSilent) 1f else 0f
  }

  fun reset() {
    rhythmHistory.fill(0f)
    bassHistory.fill(0f)
    midHistory.fill(0f)
    highHistory.fill(0f)
    historyHead = 0
    historyFilled = 0
    bandHead = 0
    bandFilled = 0
    shortEnergy = 0f
    baselineEnergy = 0f
    peakEnergySeen = 0.25f
    prevBeatTriggered = false
    elapsedSec = 0f
    activeSec = 0f
    silenceSec = 0f
    rhythmPatternScore = 0f
    intensityDelta = 0f
    transitionStrength = 0f
    beatAnticipation = 0f
    bassPatternScore = 0f
    midPatternScore = 0f
    highPatternScore = 0f
    isSilent = true
    estimatedSegment = EstimatedMusicSegment.UNKNOWN
  }

  companion object {
    private const val HISTORY_SIZE = 48
    private const val BAND_HISTORY_SIZE = 24
    private const val SILENCE_THRESHOLD = 0.025f
  }
}
