package com.sonora.musiclocal.player.analysis

import kotlin.math.abs

/**
 * Tracks approximate melodic evolution via weighted log-band spectral centroid and contour motion.
 * Distinguishes sustained chords from active melodic phrases smoothly with zero allocations.
 */
class MelodyFeatureAnalyzer {
  private var smoothedCentroid: Float = 0.5f
  private var prevCentroid: Float = 0.5f
  private var melodyMotion: Float = 0f

  fun update(bands: FloatArray, totalEnergy: Float, windowDtSec: Float): Pair<Float, Float> {
    if (totalEnergy < 0.04f) {
      melodyMotion *= 0.85f
      return melodyMotion.coerceIn(0f, 1f) to smoothedCentroid
    }

    var weightedSum = 0f
    var weightTotal = 0f
    // Focus on musical harmonic range (bands 2..10)
    for (i in 2 until minOf(11, bands.size)) {
      val e = bands[i]
      val pos = (i - 2) / 8f
      weightedSum += e * pos
      weightTotal += e
    }
    val rawCentroid = if (weightTotal > 0.001f) (weightedSum / weightTotal).coerceIn(0f, 1f) else smoothedCentroid
    smoothedCentroid += (rawCentroid - smoothedCentroid) * (windowDtSec * 8f).coerceIn(0.05f, 0.40f)

    val delta = abs(smoothedCentroid - prevCentroid)
    prevCentroid = smoothedCentroid

    // Combine harmonic movement with mid/high presence so melodic solos glide cleanly
    val rawMotion = (delta * 8.5f + totalEnergy * 0.25f).coerceIn(0f, 1f)
    val rate = if (rawMotion > melodyMotion) 0.28f else 0.11f
    melodyMotion = (melodyMotion + (rawMotion - melodyMotion) * rate).coerceIn(0f, 1f)
    return melodyMotion to smoothedCentroid
  }

  fun reset() {
    smoothedCentroid = 0.5f
    prevCentroid = 0.5f
    melodyMotion = 0f
  }
}
