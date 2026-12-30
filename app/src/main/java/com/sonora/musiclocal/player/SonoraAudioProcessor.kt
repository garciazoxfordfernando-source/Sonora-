package com.sonora.musiclocal.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.sonora.musiclocal.domain.model.SongAudioConfig
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Real-time Media3 AudioProcessor attached exclusively to Sonora's ExoPlayer AudioSink.
 *
 * Processing behavior:
 * - Bit-exact buffer copy when amplificationLevel == 0 and distortionEnabled == false.
 * - Up to +36.0 dB float-headroom amplification (UI level 0..100) with stereo-linked
 *   envelope-following peak limiter to avoid involuntary clipping when distortion is OFF.
 * - Independent asymmetric overdrive distortion with 1-pole DC blocker when distortion is ON.
 * - Smooth per-sample parameter slewing during live edits; immediate snap on track switches.
 */
@OptIn(UnstableApi::class)
@Singleton
class SonoraAudioProcessor @Inject constructor(
  private val visualizerAnalyzer: AudioVisualizerAnalyzer,
) : BaseAudioProcessor() {

  companion object {
    private const val LIMITER_CEILING = 0.92f
    private const val PARAM_SLEW_ALPHA = 0.002f
    private const val DC_BLOCKER_POLE = 0.995f
    private const val BYPASS_EPSILON = 0.0005f
  }

  @Volatile private var targetAmpLevel: Int = SongAudioConfig.DEFAULT_AMPLIFICATION_LEVEL
  @Volatile private var targetLinearGain: Float = 1.0f
  @Volatile private var targetNormalizationGain: Float = 1.0f
  @Volatile private var targetCrossfadeGain: Float = 1.0f
  @Volatile private var targetDistortionEnabled: Boolean = false
  @Volatile private var targetDistortionDrive: Float = 1.0f
  @Volatile private var targetDistortionWet: Float = 0.0f
  @Volatile private var snapPending: Boolean = true

  private var currentGain: Float = 1.0f
  private var currentDrive: Float = 1.0f
  private var currentWet: Float = 0.0f

  private var envelope: Float = 0.0f
  private var attackCoeff: Float = 0.25f
  private var releaseCoeff: Float = 0.0005f

  private var frameSamples = FloatArray(8)
  private var dcPrevIn = FloatArray(8)
  private var dcPrevOut = FloatArray(8)

  fun applyConfig(config: SongAudioConfig, immediate: Boolean = false) {
    val clampedAmp =
      config.amplificationLevel.coerceIn(
        SongAudioConfig.MIN_AMPLIFICATION_LEVEL,
        SongAudioConfig.MAX_AMPLIFICATION_LEVEL,
      )
    val clampedIntensity =
      config.distortionIntensity.coerceIn(
        SongAudioConfig.MIN_DISTORTION_INTENSITY,
        SongAudioConfig.MAX_DISTORTION_INTENSITY,
      )

    targetAmpLevel = clampedAmp
    targetLinearGain = SongAudioConfig.levelToLinearGain(clampedAmp)
    targetDistortionEnabled = config.distortionEnabled
    targetDistortionDrive = 1.0f + (clampedIntensity / 100.0f) * 18.0f
    targetDistortionWet =
      if (config.distortionEnabled) 0.25f + (clampedIntensity / 100.0f) * 0.75f else 0.0f

    if (immediate) {
      snapPending = true
    }
  }

  fun setEnhancementGains(
    normalizationGain: Float = 1.0f,
    crossfadeGain: Float = 1.0f,
    immediate: Boolean = false,
  ) {
    targetNormalizationGain = normalizationGain.coerceIn(0.35f, 2.20f)
    targetCrossfadeGain = crossfadeGain.coerceIn(0.0f, 1.0f)
    if (immediate) {
      snapPending = true
    }
  }

  private fun effectiveTargetGain(): Float =
    (targetLinearGain * targetNormalizationGain * targetCrossfadeGain).coerceIn(0.0f, 128.0f)

  fun currentConfigSnapshot(): Triple<Int, Boolean, Float> =
    Triple(targetAmpLevel, targetDistortionEnabled, effectiveTargetGain())

  override fun isActive(): Boolean = super.isActive() && outputAudioFormat != AudioFormat.NOT_SET

  override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
    if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding)) {
      throw UnhandledAudioFormatException(inputAudioFormat)
    }
    val supported =
      when (inputAudioFormat.encoding) {
        C.ENCODING_PCM_16BIT,
        C.ENCODING_PCM_FLOAT,
        C.ENCODING_PCM_24BIT,
        C.ENCODING_PCM_32BIT -> true
        else -> false
      }
    if (!supported) {
      throw UnhandledAudioFormatException(inputAudioFormat)
    }

    val sr = inputAudioFormat.sampleRate.coerceAtLeast(8_000).toFloat()
    visualizerAnalyzer.configure(inputAudioFormat.sampleRate)
    // Fast attack (~0.5 ms), smooth release (~55 ms)
    attackCoeff = (1.0f - kotlin.math.exp(-1.0f / (0.0005f * sr))).coerceIn(0.05f, 0.9f)
    releaseCoeff = (1.0f - kotlin.math.exp(-1.0f / (0.055f * sr))).coerceIn(0.0001f, 0.05f)

    if (inputAudioFormat.channelCount > frameSamples.size) {
      frameSamples = FloatArray(inputAudioFormat.channelCount)
      dcPrevIn = FloatArray(inputAudioFormat.channelCount)
      dcPrevOut = FloatArray(inputAudioFormat.channelCount)
    }
    snapPending = true
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    if (snapPending) {
      snapStateToTargets()
      snapPending = false
    }

    val isPureBypass =
      targetAmpLevel == 0 &&
        !targetDistortionEnabled &&
        abs(targetNormalizationGain - 1.0f) < BYPASS_EPSILON &&
        abs(targetCrossfadeGain - 1.0f) < BYPASS_EPSILON &&
        abs(currentGain - 1.0f) < BYPASS_EPSILON &&
        currentWet < BYPASS_EPSILON

    if (isPureBypass) {
      currentGain = 1.0f
      currentWet = 0.0f
      envelope = 0.0f
      if (visualizerAnalyzer.isObserving) {
        analyzeBypassBufferNonDestructively(inputBuffer)
      }
      val out = replaceOutputBuffer(remaining)
      out.put(inputBuffer)
      out.flip()
      return
    }

    val channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
    val bytesPerSample = inputAudioFormat.bytesPerFrame / channelCount
    val frameCount = remaining / inputAudioFormat.bytesPerFrame
    if (frameCount <= 0) return

    val out = replaceOutputBuffer(remaining)
    out.order(inputBuffer.order())

    when (inputAudioFormat.encoding) {
      C.ENCODING_PCM_16BIT -> processPcm16(inputBuffer, out, frameCount, channelCount)
      C.ENCODING_PCM_FLOAT -> processPcmFloat(inputBuffer, out, frameCount, channelCount)
      C.ENCODING_PCM_24BIT -> processPcm24(inputBuffer, out, frameCount, channelCount)
      C.ENCODING_PCM_32BIT -> processPcm32(inputBuffer, out, frameCount, channelCount)
      else -> {
        if (bytesPerSample > 0) {
          out.put(inputBuffer)
        }
      }
    }
    out.flip()
  }

  override fun onFlush() {
    snapStateToTargets()
    snapPending = false
    visualizerAnalyzer.softReset()
  }

  override fun onReset() {
    envelope = 0.0f
    dcPrevIn.fill(0.0f)
    dcPrevOut.fill(0.0f)
    snapPending = true
    visualizerAnalyzer.reset()
  }

  private fun snapStateToTargets() {
    currentGain = effectiveTargetGain()
    currentDrive = targetDistortionDrive
    currentWet = targetDistortionWet
    envelope = 0.0f
    dcPrevIn.fill(0.0f)
    dcPrevOut.fill(0.0f)
  }

  private fun processPcm16(
    input: ByteBuffer,
    output: ByteBuffer,
    frameCount: Int,
    channelCount: Int,
  ) {
    for (f in 0 until frameCount) {
      slewParameters()
      for (ch in 0 until channelCount) {
        frameSamples[ch] = input.getShort() / 32768.0f
      }
      processFrame(channelCount)
      for (ch in 0 until channelCount) {
        val pcm = (frameSamples[ch] * 32767.0f).roundToInt().coerceIn(-32768, 32767).toShort()
        output.putShort(pcm)
      }
    }
  }

  private fun processPcmFloat(
    input: ByteBuffer,
    output: ByteBuffer,
    frameCount: Int,
    channelCount: Int,
  ) {
    for (f in 0 until frameCount) {
      slewParameters()
      for (ch in 0 until channelCount) {
        frameSamples[ch] = input.getFloat()
      }
      processFrame(channelCount)
      for (ch in 0 until channelCount) {
        output.putFloat(frameSamples[ch])
      }
    }
  }

  private fun processPcm24(
    input: ByteBuffer,
    output: ByteBuffer,
    frameCount: Int,
    channelCount: Int,
  ) {
    for (f in 0 until frameCount) {
      slewParameters()
      for (ch in 0 until channelCount) {
        val b0 = input.get().toInt() and 0xFF
        val b1 = input.get().toInt() and 0xFF
        val b2 = input.get().toInt()
        val raw = (b2 shl 16) or (b1 shl 8) or b0
        frameSamples[ch] = raw / 8388608.0f
      }
      processFrame(channelCount)
      for (ch in 0 until channelCount) {
        val scaled = (frameSamples[ch] * 8388607.0f).roundToInt().coerceIn(-8388608, 8388607)
        output.put((scaled and 0xFF).toByte())
        output.put(((scaled ushr 8) and 0xFF).toByte())
        output.put(((scaled ushr 16) and 0xFF).toByte())
      }
    }
  }

  private fun processPcm32(
    input: ByteBuffer,
    output: ByteBuffer,
    frameCount: Int,
    channelCount: Int,
  ) {
    for (f in 0 until frameCount) {
      slewParameters()
      for (ch in 0 until channelCount) {
        frameSamples[ch] = (input.getInt() / 2147483648.0).toFloat()
      }
      processFrame(channelCount)
      for (ch in 0 until channelCount) {
        val scaled = (frameSamples[ch] * 2147483647.0).roundToInt()
        output.putInt(scaled)
      }
    }
  }

  private fun slewParameters() {
    val desiredGain = effectiveTargetGain()
    val gDiff = desiredGain - currentGain
    currentGain =
      if (abs(gDiff) < BYPASS_EPSILON) desiredGain
      else currentGain + gDiff * PARAM_SLEW_ALPHA

    val dDiff = targetDistortionDrive - currentDrive
    currentDrive =
      if (abs(dDiff) < BYPASS_EPSILON) targetDistortionDrive
      else currentDrive + dDiff * PARAM_SLEW_ALPHA

    val wDiff = targetDistortionWet - currentWet
    currentWet =
      if (abs(wDiff) < BYPASS_EPSILON) targetDistortionWet
      else currentWet + wDiff * PARAM_SLEW_ALPHA
  }

  private fun processFrame(channelCount: Int) {
    var framePeak = 0.0f
    for (ch in 0 until channelCount) {
      val boosted = frameSamples[ch] * currentGain
      frameSamples[ch] = boosted
      val absVal = abs(boosted)
      if (absVal > framePeak) framePeak = absVal
    }

    val envCoeff = if (framePeak > envelope) attackCoeff else releaseCoeff
    envelope += (framePeak - envelope) * envCoeff
    val limiterGain = if (envelope > LIMITER_CEILING) LIMITER_CEILING / envelope else 1.0f

    val applyDistortion = targetDistortionEnabled || currentWet >= BYPASS_EPSILON
    val observeAudio = visualizerAnalyzer.isObserving
    var monoSum = 0.0f

    if (!applyDistortion) {
      for (ch in 0 until channelCount) {
        val limited = frameSamples[ch] * limiterGain
        val outSample = softAntiClip(limited).coerceIn(-0.99f, 0.99f)
        frameSamples[ch] = outSample
        if (observeAudio) monoSum += outSample
      }
      if (observeAudio) {
        visualizerAnalyzer.feedMonoSample(monoSum / channelCount)
      }
      return
    }

    val wet = currentWet.coerceIn(0.0f, 1.0f)
    val dryMix = 1.0f - wet * 0.65f
    for (ch in 0 until channelCount) {
      val boosted = frameSamples[ch]
      val clean = softAntiClip(boosted * limiterGain)

      // Asymmetric overdrive waveshaping with 1-pole DC blocker
      val preNorm = boosted / (1.0f + abs(boosted) * 0.12f)
      val shapedInput = preNorm * currentDrive + 0.14f * currentDrive * preNorm * abs(preNorm)
      val wetRaw = tanh(shapedInput.toDouble()).toFloat()

      val dcBlocked = wetRaw - dcPrevIn[ch] + DC_BLOCKER_POLE * dcPrevOut[ch]
      dcPrevIn[ch] = wetRaw
      dcPrevOut[ch] = dcBlocked

      val mixed = clean * dryMix + dcBlocked * wet
      val ceiling = (0.92 * tanh(mixed / 0.92)).toFloat()
      val outSample = ceiling.coerceIn(-0.98f, 0.98f)
      frameSamples[ch] = outSample
      if (observeAudio) monoSum += outSample
    }
    if (observeAudio) {
      visualizerAnalyzer.feedMonoSample(monoSum / channelCount)
    }
  }

  private fun analyzeBypassBufferNonDestructively(input: ByteBuffer) {
    val savedPos = input.position()
    val channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
    val bytesPerFrame = inputAudioFormat.bytesPerFrame.coerceAtLeast(1)
    val frameCount = input.remaining() / bytesPerFrame
    val invChannels = 1.0f / channelCount

    when (inputAudioFormat.encoding) {
      C.ENCODING_PCM_16BIT -> {
        for (f in 0 until frameCount) {
          var sum = 0.0f
          for (ch in 0 until channelCount) {
            sum += input.getShort() / 32768.0f
          }
          visualizerAnalyzer.feedMonoSample(sum * invChannels)
        }
      }
      C.ENCODING_PCM_FLOAT -> {
        for (f in 0 until frameCount) {
          var sum = 0.0f
          for (ch in 0 until channelCount) {
            sum += input.getFloat()
          }
          visualizerAnalyzer.feedMonoSample(sum * invChannels)
        }
      }
      C.ENCODING_PCM_24BIT -> {
        for (f in 0 until frameCount) {
          var sum = 0.0f
          for (ch in 0 until channelCount) {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt()
            val raw = (b2 shl 16) or (b1 shl 8) or b0
            sum += raw / 8388608.0f
          }
          visualizerAnalyzer.feedMonoSample(sum * invChannels)
        }
      }
      C.ENCODING_PCM_32BIT -> {
        for (f in 0 until frameCount) {
          var sum = 0.0f
          for (ch in 0 until channelCount) {
            sum += (input.getInt() / 2147483648.0).toFloat()
          }
          visualizerAnalyzer.feedMonoSample(sum * invChannels)
        }
      }
    }
    input.position(savedPos)
  }

  private fun softAntiClip(sample: Float): Float {
    val a = abs(sample)
    if (a <= 0.94f) return sample
    val excess = (a - 0.94f) * 12.0f
    val shaped = 0.94f + 0.05f * tanh(excess.toDouble()).toFloat()
    return sign(sample) * shaped
  }
}
