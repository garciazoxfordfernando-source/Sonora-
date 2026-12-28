package com.sonora.system.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.sonora.contract.SonoraSystemContract
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Analizador PCM interno de Media3 sin permisos invasivos (sin RECORD_AUDIO, sin micrófono,
 * sin AudioPlaybackCapture). Lee exclusivamente el flujo PCM propio de ExoPlayer dentro de
 * Sonora System y publica snapshots compactos para los 12 efectos visuales de Sonora.
 */
@androidx.media3.common.util.UnstableApi
class SystemPcmAudioAnalyzerProcessor : BaseAudioProcessor() {

  private val snapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_SIZE)
  private var sampleRateHz: Int = 44100
  private var channelCount: Int = 2
  private var lowPassState = 0f
  private var midPassState = 0f
  private var prevEnergy = 0f
  private var beatPhase = 0f
  private var lastPublishNs = 0L

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8000)
    channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val startPos = inputBuffer.position()
    val remaining = inputBuffer.remaining()
    if (remaining <= 0) return

    // Copia pass-through sin alterar el audio
    val out = replaceOutputBuffer(remaining)
    out.put(inputBuffer)
    out.flip()

    // Analiza sobre los bytes recibidos (PCM 16-bit LE)
    val nowNs = System.nanoTime()
    if (nowNs - lastPublishNs >= 25_000_000L) {
      lastPublishNs = nowNs
      inputBuffer.position(startPos)
      analyzePcm16(inputBuffer, remaining)
      SonoraSystemSessionBridge.publishAudioSnapshot(snapshot)
    }
  }

  private fun analyzePcm16(buf: ByteBuffer, byteCount: Int) {
    val frameStep = 2 * channelCount
    val frameCount = (byteCount / frameStep).coerceAtLeast(1)
    val stride = (frameCount / 128).coerceAtLeast(1)
    var sumLowSq = 0f
    var sumMidSq = 0f
    var sumHighSq = 0f
    var sumAllSq = 0f
    var prevSample = 0f
    var n = 0

    var idx = 0
    while (idx < frameCount) {
      val offset = buf.position() + idx * frameStep
      if (offset + 1 >= buf.limit()) break
      val lo = buf.get(offset).toInt() and 0xFF
      val hi = buf.get(offset + 1).toInt()
      val s = ((hi shl 8) or lo).toShort() / 32768f

      // Filtros IIR ligeros de primer orden para separar graves / medios / agudos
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
    if (n == 0) return

    val bass = (sqrt(sumLowSq / n) * 4.0f).coerceIn(0f, 1f)
    val mid = (sqrt(sumMidSq / n) * 4.5f).coerceIn(0f, 1f)
    val high = (sqrt(sumHighSq / n) * 6.0f).coerceIn(0f, 1f)
    val energy = (sqrt(sumAllSq / n) * 3.5f).coerceIn(0f, 1f)
    val delta = (energy - prevEnergy).coerceAtLeast(0f)
    val impact = (delta * 3.8f + bass * 0.25f).coerceIn(0f, 1f)
    val transition = (abs(energy - prevEnergy) * 2.5f).coerceIn(0f, 1f)
    prevEnergy = prevEnergy * 0.72f + energy * 0.28f

    val vocal = (mid * 1.15f - bass * 0.25f).coerceIn(0f, 1f)
    val rhythm = (impact * 0.65f + bass * 0.35f).coerceIn(0f, 1f)
    beatPhase = (beatPhase + 0.055f + rhythm * 0.03f) % 1f
    val melody = (mid * 0.55f + high * 0.45f).coerceIn(0f, 1f)
    val pitch = ((high + 0.1f) / (bass + high + 0.2f)).coerceIn(0f, 1f)
    val overall = ((bass + mid + high) / 3f * 0.7f + energy * 0.3f).coerceIn(0f, 1f)

    snapshot[SonoraSystemContract.SNAPSHOT_IDX_BASS] = bass
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MID] = mid
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_HIGH] = high
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_OVERALL] = overall
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_IMPACT] = impact
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_VOCAL] = vocal
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM] = rhythm
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_BPM] = 120f
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_PHASE] = beatPhase
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY] = melody
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY_PITCH] = pitch
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_ENERGY] = energy
    snapshot[SonoraSystemContract.SNAPSHOT_IDX_TRANSITION] = transition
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

    for (sIdx in 0 until SonoraSystemContract.SNAPSHOT_SEGMENT_COUNT) {
      val band = snapshot[SonoraSystemContract.SNAPSHOT_BANDS_OFFSET + (sIdx % SonoraSystemContract.SNAPSHOT_BAND_COUNT)]
      val ripple = (prevSample * 0.05f)
      snapshot[SonoraSystemContract.SNAPSHOT_SEGMENTS_OFFSET + sIdx] = (band + ripple).coerceIn(0f, 1f)
    }
  }
}
