package com.sonora.system.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.sonora.contract.AudioVisualizationIntelligence
import com.sonora.contract.SonoraSystemContract
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Analizador PCM interno de Media3 sin permisos invasivos (sin RECORD_AUDIO, sin micrófono,
 * sin AudioPlaybackCapture). Lee exclusivamente el flujo PCM propio de ExoPlayer dentro de
 * Sonora System y publica snapshots compactos v2 (58 floats) con inteligencia de visualización.
 *
 * Optimizaciones:
 * - Cero asignaciones por fotograma / buffer.
 * - Pass-through bit-a-bit cuando `normalizationGain == 1.0f` (audio original intacto).
 * - Estimación real de BPM por intervalos entre picos (sin valor fijo 120f).
 * - Suspende envíos IPC cuando el flujo lleva >1.5s en silencio continuo (ahorro de batería).
 */
@androidx.media3.common.util.UnstableApi
class SystemPcmAudioAnalyzerProcessor : BaseAudioProcessor() {

  private val snapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE)
  private val vizIntelligence = AudioVisualizationIntelligence()
  private val beatIntervals = FloatArray(8)
  private var beatIntervalHead = 0
  private var beatIntervalCount = 0

  private var sampleRateHz: Int = 44_100
  private var channelCount: Int = 2
  private var lowPassState = 0f
  private var midPassState = 0f
  private var prevEnergy = 0f
  private var estimatedBpm = 112f
  private var beatPhase = 0f
  private var timeSinceLastBeatSec = 0f
  private var lastPublishNs = 0L
  private var silentSinceNs = 0L
  private var hasSeenAudio = false
  private var leadingSilenceSamples = 0L

  @Volatile private var targetNormalizationGain: Float = 1.0f
  @Volatile var positionMsHint: Long = -1L
  @Volatile var durationMsHint: Long = -1L

  fun setNormalizationGain(gain: Float) {
    targetNormalizationGain =
      if (gain.isFinite()) gain.coerceIn(
        AudioEnhancementEngine.MIN_NORMALIZATION_GAIN,
        AudioEnhancementEngine.MAX_NORMALIZATION_GAIN,
      ) else 1.0f
  }

  fun currentLeadingSilenceMs(): Long =
    if (sampleRateHz > 0) (leadingSilenceSamples * 1_000L) / sampleRateHz.toLong() else 0L

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
    channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val startPos = inputBuffer.position()
    val remaining = inputBuffer.remaining()
    if (remaining <= 0) return

    val gain = targetNormalizationGain
    val isPurePassThrough = abs(gain - 1.0f) < 0.005f

    val out = replaceOutputBuffer(remaining)
    if (isPurePassThrough) {
      out.put(inputBuffer)
    } else {
      val sampleCount = remaining / 2
      for (i in 0 until sampleCount) {
        val scaled = (inputBuffer.getShort() * gain).roundToInt().coerceIn(-32_768, 32_767).toShort()
        out.putShort(scaled)
      }
      if (inputBuffer.hasRemaining()) {
        out.put(inputBuffer)
      }
    }
    out.flip()

    val nowNs = System.nanoTime()
    val elapsedNs = nowNs - lastPublishNs
    if (lastPublishNs == 0L || elapsedNs >= PUBLISH_INTERVAL_NS) {
      val dtSec =
        if (lastPublishNs == 0L) 0.03f
        else (elapsedNs / 1_000_000_000f).coerceIn(0.01f, 0.20f)
      lastPublishNs = nowNs

      val savedLimit = inputBuffer.limit()
      inputBuffer.position(startPos)
      val active = analyzePcm16(inputBuffer, remaining, dtSec)
      inputBuffer.limit(savedLimit)
      inputBuffer.position(startPos + remaining)

      if (active) {
        silentSinceNs = 0L
        SonoraSystemSessionBridge.publishAudioSnapshot(snapshot)
      } else {
        if (silentSinceNs == 0L) silentSinceNs = nowNs
        // Envía fotogramas de caída durante ~1.5s y luego suspende pushes IPC durante silencio continuo
        if (nowNs - silentSinceNs < SILENCE_PUSH_GRACE_NS) {
          SonoraSystemSessionBridge.publishAudioSnapshot(snapshot)
        }
      }
    }
  }

  private fun analyzePcm16(buf: ByteBuffer, byteCount: Int, dtSec: Float): Boolean {
    val frameStep = 2 * channelCount
    val frameCount = (byteCount / frameStep).coerceAtLeast(1)
    val stride = (frameCount / 128).coerceAtLeast(1)
    var sumLowSq = 0f
    var sumMidSq = 0f
    var sumHighSq = 0f
    var sumAllSq = 0f
    var peakAbs = 0f
    var prevSample = 0f
    var n = 0

    var idx = 0
    val basePos = buf.position()
    val limit = buf.limit()
    while (idx < frameCount) {
      val offset = basePos + idx * frameStep
      if (offset + 1 >= limit) break
      val lo = buf.get(offset).toInt() and 0xFF
      val hi = buf.get(offset + 1).toInt()
      val s = ((hi shl 8) or lo).toShort() / 32768f
      val a = abs(s)
      if (a > peakAbs) peakAbs = a

      lowPassState += (s - lowPassState) * 0.06f
      val hpTmp = s - lowPassState
      midPassState += (hpTmp - midPassState) * 0.28f
      val highSig = hpTmp - midPassState

      sumLowSq += lowPassState * lowPassState
      sumMidSq += midPassState * midPassState
      sumHighSq += highSig * highSig
      sumAllSq += s * s
      prevSample = s
      n++
      idx += stride
    }
    if (n == 0) return false

    if (!hasSeenAudio) {
      if (peakAbs >= AudioEnhancementEngine.DEFAULT_SILENCE_THRESHOLD) {
        hasSeenAudio = true
      } else {
        leadingSilenceSamples += frameCount.toLong()
      }
    }

    val bass = (sqrt(sumLowSq / n) * 4.0f).coerceIn(0f, 1f)
    val mid = (sqrt(sumMidSq / n) * 4.5f).coerceIn(0f, 1f)
    val high = (sqrt(sumHighSq / n) * 6.0f).coerceIn(0f, 1f)
    val energy = (sqrt(sumAllSq / n) * 3.5f).coerceIn(0f, 1f)
    val delta = (energy - prevEnergy).coerceAtLeast(0f)
    val impact = (delta * 3.8f + bass * 0.25f).coerceIn(0f, 1f)
    prevEnergy = prevEnergy * 0.72f + energy * 0.28f

    // Estimación real de BPM por intervalos entre impactos (octave-folded 68..176 BPM)
    timeSinceLastBeatSec += dtSec
    val beatHit = impact > 0.56f && timeSinceLastBeatSec in 0.28f..1.45f
    if (beatHit) {
      var ioi = timeSinceLastBeatSec
      while (ioi < 0.34f) ioi *= 2f
      while (ioi > 0.88f) ioi *= 0.5f
      beatIntervals[beatIntervalHead] = ioi
      beatIntervalHead = (beatIntervalHead + 1) % beatIntervals.size
      if (beatIntervalCount < beatIntervals.size) beatIntervalCount++
      timeSinceLastBeatSec = 0f

      if (beatIntervalCount >= 3) {
        var sum = 0f
        for (i in 0 until beatIntervalCount) sum += beatIntervals[i]
        val candidate = (60f / (sum / beatIntervalCount)).coerceIn(68f, 176f)
        estimatedBpm += (candidate - estimatedBpm) * 0.25f
      }
      beatPhase = if (beatPhase > 0.5f) beatPhase + (1f - beatPhase) * 0.3f else beatPhase * 0.7f
    } else if (timeSinceLastBeatSec > 2.4f) {
      timeSinceLastBeatSec = 2.4f
    }

    val vocal = (mid * 1.15f - bass * 0.25f).coerceIn(0f, 1f)
    val rhythm = (impact * 0.65f + bass * 0.35f).coerceIn(0f, 1f)
    beatPhase = (beatPhase + (estimatedBpm / 60f) * dtSec) % 1f
    val melody = (mid * 0.55f + high * 0.45f).coerceIn(0f, 1f)
    val pitch = ((high + 0.1f) / (bass + high + 0.2f)).coerceIn(0f, 1f)
    val overall = ((bass + mid + high) / 3f * 0.7f + energy * 0.3f).coerceIn(0f, 1f)

    vizIntelligence.update(
      bass = bass,
      mid = mid,
      high = high,
      energy = energy,
      vocalActivity = vocal,
      impact = impact,
      tempoPhase = beatPhase,
      dtSecRaw = dtSec,
      positionMs = positionMsHint,
      durationMs = durationMsHint,
    )

    snapshot[SonoraSystemContract.SNAPSHOT_IDX_BASS] = bass
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MID] = mid
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_HIGH] = high
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_OVERALL] = overall
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_IMPACT] = impact
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_VOCAL] = vocal
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM] = rhythm
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_BPM] = estimatedBpm
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_PHASE] = beatPhase
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY] = melody
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY_PITCH] = pitch
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_ENERGY] = energy
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TRANSITION] = vizIntelligence.transitionStrength
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_ENDING_FADE] = 1f

    for (b in 0 until SonoraSystemContract.SNAPSHOT_BAND_COUNT) {
      val f = b.toFloat() / (SonoraSystemContract.SNAPSHOT_BAND_COUNT - 1)
      val v =
        when {
          f < 0.33f -> bass * (1f - f * 0.35f) + impact * 0.2f
          f < 0.68f -> mid * (0.85f + vocal * 0.25f)
          else -> high * (0.82f + melody * 0.25f)
        }
      snapshot[SonoraSystemContract.SNAPSHOT_BANDS_OFFSET + b] = v.coerceIn(0f, 1f)
    }

    val ripple = prevSample * 0.05f
    for (sIdx in 0 until SonoraSystemContract.SNAPSHOT_SEGMENT_COUNT) {
      val band = snapshot[SonoraSystemContract.SNAPSHOT_BANDS_OFFSET + (sIdx % SonoraSystemContract.SNAPSHOT_BAND_COUNT)]
      snapshot[SonoraSystemContract.SNAPSHOT_SEGMENTS_OFFSET + sIdx] = (band + ripple).coerceIn(0f, 1f)
    }

    vizIntelligence.writeToSnapshotV2(snapshot)
    return !vizIntelligence.isSilent
  }

  override fun onReset() {
    lowPassState = 0f
    midPassState = 0f
    prevEnergy = 0f
    estimatedBpm = 112f
    beatPhase = 0f
    timeSinceLastBeatSec = 0f
    beatIntervals.fill(0f)
    beatIntervalHead = 0
    beatIntervalCount = 0
    lastPublishNs = 0L
    silentSinceNs = 0L
    hasSeenAudio = false
    leadingSilenceSamples = 0L
    snapshot.fill(0f)
    vizIntelligence.reset()
  }

  companion object {
    private const val PUBLISH_INTERVAL_NS = 28_000_000L // ~35 Hz análisis equilibrado CPU/fluidez
    private const val SILENCE_PUSH_GRACE_NS = 1_500_000_000L
  }
}
