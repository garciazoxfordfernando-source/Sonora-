package com.sonora.musiclocal.player.analysis

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Sample-rate adaptive crossover filter bank producing bass, mid, vocal-formant, presence,
 * high, and 12 log-spaced energy bands directly from Sonora's mono PCM stream.
 * Zero allocations on the audio thread.
 */
class FrequencyAnalyzer {
  companion object {
    const val BAND_COUNT = MusicalFeatureState.BAND_COUNT
    // Log-spaced 1-pole low-pass cutoff frequencies in Hz
    private val CUTOFF_HZ =
      doubleArrayOf(
        85.0,
        140.0,
        220.0,
        340.0,
        520.0,
        780.0,
        1_150.0,
        1_750.0,
        2_600.0,
        3_800.0,
        5_600.0,
        8_200.0,
      )
  }

  private val coeffs = FloatArray(BAND_COUNT)
  private val lpState = FloatArray(BAND_COUNT)
  private val bandSqAccum = FloatArray(BAND_COUNT)
  private var totalSqAccum: Float = 0f
  private var count: Int = 0

  var rawBass: Float = 0f
    private set
  var rawMid: Float = 0f
    private set
  var rawHigh: Float = 0f
    private set
  var rawTotal: Float = 0f
    private set
  var rawVocalBand: Float = 0f
    private set
  var rawFlankBand: Float = 0f
    private set
  var zeroCrossings: Int = 0
    private set
  private var prevSample: Float = 0f

  val rawBands = FloatArray(BAND_COUNT)

  init {
    configure(44_100)
  }

  fun configure(sampleRateHz: Int) {
    val sr = sampleRateHz.coerceIn(8_000, 192_000).toDouble()
    for (i in 0 until BAND_COUNT) {
      val clampedHz = CUTOFF_HZ[i].coerceAtMost(sr * 0.45)
      coeffs[i] = (1.0 - exp(-2.0 * PI * clampedHz / sr)).toFloat().coerceIn(0.002f, 0.90f)
    }
  }

  fun processSample(sample: Float) {
    if ((sample >= 0f && prevSample < 0f) || (sample < 0f && prevSample >= 0f)) {
      zeroCrossings++
    }
    prevSample = sample

    var prevLp = 0f
    for (i in 0 until BAND_COUNT) {
      val lp = lpState[i] + coeffs[i] * (sample - lpState[i])
      lpState[i] = lp
      val bandSample = lp - prevLp
      bandSqAccum[i] += bandSample * bandSample
      prevLp = lp
    }
    // Capture air/cymbal energy above top cutoff into highest band
    val air = sample - prevLp
    bandSqAccum[BAND_COUNT - 1] += air * air
    totalSqAccum += sample * sample
    count++
  }

  fun flushWindow(adaptiveScale: Float): Int {
    val n = count.coerceAtLeast(1)
    val inv = 1f / n
    for (i in 0 until BAND_COUNT) {
      rawBands[i] = sqrt(bandSqAccum[i] * inv) * adaptiveScale
      bandSqAccum[i] = 0f
    }
    rawTotal = sqrt(totalSqAccum * inv) * adaptiveScale
    totalSqAccum = 0f

    // Group log bands into macro acoustic regions using L2 energy sum (zero allocations)
    // so narrowband tones (e.g. solo voices, flute, bass guitar) retain real amplitude.
    val b0 = rawBands[0] * 1.05f
    val b1 = rawBands[1] * 0.95f
    val b2 = rawBands[2] * 0.78f
    rawBass = sqrt(b0 * b0 + b1 * b1 + b2 * b2).coerceIn(0f, 1.5f)

    val m3 = rawBands[3]
    val m4 = rawBands[4]
    val m5 = rawBands[5]
    val m6 = rawBands[6]
    val m7 = rawBands[7]
    rawMid = sqrt(m3 * m3 + m4 * m4 + m5 * m5 + m6 * m6 + m7 * m7).coerceIn(0f, 1.5f)

    val h8 = rawBands[8] * 0.9f
    val h9 = rawBands[9]
    val h10 = rawBands[10] * 1.15f
    val h11 = rawBands[11] * 1.30f
    rawHigh = sqrt(h8 * h8 + h9 * h9 + h10 * h10 + h11 * h11).coerceIn(0f, 1.5f)

    // Vocal formant focus (~340Hz - 3.4kHz) vs flanking sub-bass + air bands
    val v3 = rawBands[3] * 0.8f
    val v4 = rawBands[4]
    val v5 = rawBands[5] * 1.1f
    val v6 = rawBands[6] * 1.1f
    val v7 = rawBands[7] * 0.95f
    val v8 = rawBands[8] * 0.7f
    rawVocalBand =
      sqrt(v3 * v3 + v4 * v4 + v5 * v5 + v6 * v6 + v7 * v7 + v8 * v8).coerceIn(0f, 1.5f)

    val f0 = rawBands[0] * 1.05f
    val f1 = rawBands[1] * 0.85f
    val f10 = rawBands[10] * 0.85f
    val f11 = rawBands[11]
    rawFlankBand = sqrt(f0 * f0 + f1 * f1 + f10 * f10 + f11 * f11).coerceIn(0f, 1.5f)

    val zc = zeroCrossings
    zeroCrossings = 0
    count = 0
    return zc
  }

  fun rawWindowTotalRms(): Float {
    val n = count.coerceAtLeast(1)
    return sqrt(totalSqAccum / n)
  }

  fun reset() {
    lpState.fill(0f)
    bandSqAccum.fill(0f)
    rawBands.fill(0f)
    totalSqAccum = 0f
    count = 0
    zeroCrossings = 0
    prevSample = 0f
    rawBass = 0f
    rawMid = 0f
    rawHigh = 0f
    rawTotal = 0f
    rawVocalBand = 0f
    rawFlankBand = 0f
  }
}
