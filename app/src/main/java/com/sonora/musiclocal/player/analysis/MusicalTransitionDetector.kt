package com.sonora.musiclocal.player.analysis

import com.sonora.musiclocal.domain.model.SongPhase
import kotlin.math.abs

/**
 * Tracks macro energy transitions (section changes, drops, builds) and song evolution phase
 * (`SILENCE`, `INTRO`, `ACTIVE`, `ENDING_FADE`) without confusing brief mid-song pauses or
 * quiet verses with the true end of the song.
 */
class MusicalTransitionDetector {
  private var shortEnergy: Float = 0f
  private var longEnergy: Float = 0f
  private var transitionState: Float = 0f
  private var fadeFactor: Float = 1f
  private var currentPhase: SongPhase = SongPhase.SILENCE
  private var quietDurationSec: Float = 0f
  private var activeDurationSec: Float = 0f
  private var nearEndHint: Boolean = false
  private var remainingMsHint: Long = Long.MAX_VALUE

  fun updateTrackProgress(positionMs: Long, durationMs: Long) {
    if (durationMs > 8_000L && positionMs >= 0L) {
      val remaining = (durationMs - positionMs).coerceAtLeast(0L)
      remainingMsHint = remaining
      nearEndHint = remaining <= 7_000L
    } else {
      remainingMsHint = Long.MAX_VALUE
      nearEndHint = false
    }
  }

  fun update(totalEnergy: Float, vocalActivity: Float, windowDtSec: Float): Triple<Float, SongPhase, Float> {
    shortEnergy += (totalEnergy - shortEnergy) * (windowDtSec * 4.5f).coerceIn(0.03f, 0.35f)
    longEnergy += (totalEnergy - longEnergy) * (windowDtSec * 0.45f).coerceIn(0.005f, 0.06f)

    // Detect sharp macro energy shifts (drops, chorus entries, breakdowns)
    val diff = abs(shortEnergy - longEnergy)
    val rawTransition =
      if (diff > 0.14f && maxOf(shortEnergy, longEnergy) > 0.12f) {
        ((diff - 0.12f) * 3.0f).coerceIn(0f, 1f)
      } else {
        0f
      }
    transitionState =
      if (rawTransition > transitionState) {
        transitionState + (rawTransition - transitionState) * 0.38f
      } else {
        transitionState * (1f - windowDtSec * 2.2f).coerceIn(0.84f, 0.98f)
      }

    // Track quiet vs active time carefully so short rests don't trigger ENDING_FADE
    if (totalEnergy > 0.045f || vocalActivity > 0.25f) {
      activeDurationSec += windowDtSec
      quietDurationSec = 0f
    } else {
      quietDurationSec += windowDtSec
    }

    val isTrulyEnding =
      nearEndHint &&
        (remainingMsHint <= 3_500L || (shortEnergy < longEnergy * 0.72f && vocalActivity < 0.22f))

    currentPhase =
      when {
        isTrulyEnding -> SongPhase.ENDING_FADE
        activeDurationSec < 4.5f && (totalEnergy > 0.04f || vocalActivity > 0.20f) -> SongPhase.INTRO
        quietDurationSec > 2.2f && activeDurationSec < 1f -> SongPhase.SILENCE
        totalEnergy < 0.025f && quietDurationSec > 4.0f && !nearEndHint -> SongPhase.SILENCE
        else -> SongPhase.ACTIVE
      }

    val targetFade =
      when {
        currentPhase == SongPhase.ENDING_FADE -> {
          // Smoothly taper down at the real end, preserving vocal activity when singing to the fade
          val byTime =
            if (remainingMsHint != Long.MAX_VALUE) (remainingMsHint / 4_500f).coerceIn(0.08f, 1f)
            else 0.65f
          val vocalHold = if (vocalActivity > 0.30f) 0.35f else 0f
          maxOf(byTime, vocalHold).coerceIn(0f, 1f)
        }
        else -> 1f
      }
    val fadeRate = if (targetFade < fadeFactor) 0.08f else 0.22f
    fadeFactor += (targetFade - fadeFactor) * fadeRate

    return Triple(transitionState.coerceIn(0f, 1f), currentPhase, fadeFactor.coerceIn(0f, 1f))
  }

  fun onTrackChanged() {
    shortEnergy = 0f
    longEnergy = 0f
    transitionState = 0f
    fadeFactor = 1f
    currentPhase = SongPhase.INTRO
    quietDurationSec = 0f
    activeDurationSec = 0f
    nearEndHint = false
    remainingMsHint = Long.MAX_VALUE
  }

  fun reset() {
    onTrackChanged()
    currentPhase = SongPhase.SILENCE
  }
}
