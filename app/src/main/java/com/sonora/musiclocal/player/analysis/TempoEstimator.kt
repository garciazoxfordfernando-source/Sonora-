package com.sonora.musiclocal.player.analysis

import kotlin.math.abs

/**
 * Estimates musical tempo (BPM) and continuous rhythmic drive from inter-onset intervals (IOI)
 * produced by [BeatDetector]. Zero allocations, octave-folded into natural musical range (68..176).
 */
class TempoEstimator {
  private val intervals = FloatArray(12)
  private var writeIdx = 0
  private var filledCount = 0
  private var timeSinceLastBeatSec = 0f

  var bpm: Float = 120f
    private set
  var phase: Float = 0f
    private set
  var rhythmStrength: Float = 0f
    private set

  fun update(beatTriggered: Boolean, energy: Float, windowDtSec: Float) {
    timeSinceLastBeatSec += windowDtSec

    if (beatTriggered && timeSinceLastBeatSec in 0.28f..1.45f) {
      var normalizedIoi = timeSinceLastBeatSec
      // Fold half/double-time into 68..176 BPM musical band
      while (normalizedIoi < 0.34f) normalizedIoi *= 2f
      while (normalizedIoi > 0.88f) normalizedIoi *= 0.5f

      intervals[writeIdx] = normalizedIoi
      writeIdx = (writeIdx + 1) % intervals.size
      if (filledCount < intervals.size) filledCount++
      timeSinceLastBeatSec = 0f

      if (filledCount >= 3) {
        var sum = 0f
        for (i in 0 until filledCount) sum += intervals[i]
        val avgIoi = sum / filledCount
        var variance = 0f
        for (i in 0 until filledCount) {
          val d = intervals[i] - avgIoi
          variance += d * d
        }
        val stdRatio = kotlin.math.sqrt(variance / filledCount) / avgIoi.coerceAtLeast(0.05f)
        val candidateBpm = (60f / avgIoi).coerceIn(68f, 176f)
        // Smooth BPM update weighted by interval consistency
        val trust = (1f - stdRatio * 1.4f).coerceIn(0.05f, 0.35f)
        bpm += (candidateBpm - bpm) * trust
      }
      // Gentle phase nudge toward detected beat down-point
      phase = if (phase > 0.5f) phase + (1f - phase) * 0.35f else phase * 0.65f
      if (phase >= 1f) phase -= 1f
    } else if (timeSinceLastBeatSec > 2.4f) {
      timeSinceLastBeatSec = 2.4f
    }

    val beatsPerSec = (bpm / 60f).coerceIn(0.8f, 3.2f)
    phase = (phase + beatsPerSec * windowDtSec) % 1f

    // Continuous rhythmic pulse curve modulated by live energy & beat recency
    val recencyBoost = (1f - (timeSinceLastBeatSec / 1.8f).coerceIn(0f, 1f))
    val pulseCurve = (1f - abs(phase - 0.12f) * 2.1f).coerceIn(0f, 1f)
    val targetRhythm =
      if (energy < 0.04f) 0f
      else (pulseCurve * 0.65f + recencyBoost * 0.35f) * (0.40f + energy * 0.60f)
    val rate = if (targetRhythm > rhythmStrength) 0.35f else 0.12f
    rhythmStrength = (rhythmStrength + (targetRhythm - rhythmStrength) * rate).coerceIn(0f, 1f)
  }

  fun reset() {
    intervals.fill(0f)
    writeIdx = 0
    filledCount = 0
    timeSinceLastBeatSec = 0f
    bpm = 120f
    phase = 0f
    rhythmStrength = 0f
  }
}
