package com.sonora.musiclocal.player.analysis

/**
 * Detects kicks, claps, and musical impacts using dual-band onset flux with refractory cooldown
 * to avoid double-triggers and false positives during steady loud passages.
 */
class BeatDetector {
  private var slowBassAvg: Float = 0.08f
  private var prevBass: Float = 0f
  private var prevTotal: Float = 0f
  private var slowFluxAvg: Float = 0.04f
  private var cooldownSec: Float = 0f
  private var impactState: Float = 0f
  var didTriggerThisWindow: Boolean = false
    private set

  fun update(bass: Float, total: Float, windowDtSec: Float): Float {
    didTriggerThisWindow = false
    cooldownSec = (cooldownSec - windowDtSec).coerceAtLeast(0f)

    val bassFlux = (bass - prevBass).coerceAtLeast(0f)
    val totalFlux = (total - prevTotal).coerceAtLeast(0f)
    prevBass = bass
    prevTotal = total

    val combinedFlux = bassFlux * 0.72f + totalFlux * 0.28f
    val prevSlowBass = slowBassAvg
    slowBassAvg = slowBassAvg * 0.94f + bass * 0.06f
    slowFluxAvg = slowFluxAvg * 0.92f + combinedFlux * 0.08f

    val bassSurge = bass > 0.12f && bass > prevSlowBass * 1.32f
    val fluxSpike = combinedFlux > 0.055f && combinedFlux > slowFluxAvg * 1.95f

    if (cooldownSec <= 0f && (bassSurge || fluxSpike)) {
      val strength =
        ((bass - prevSlowBass).coerceAtLeast(0f) * 1.9f + combinedFlux * 2.4f)
          .coerceIn(0.32f, 1.0f)
      if (strength > impactState * 0.75f) {
        impactState = maxOf(impactState, strength)
        didTriggerThisWindow = true
        cooldownSec = 0.19f // ~315 BPM max physical onset separation
      }
    } else {
      impactState *= (1f - windowDtSec * 8.5f).coerceIn(0.70f, 0.94f)
    }

    return impactState.coerceIn(0f, 1f)
  }

  fun reset() {
    slowBassAvg = 0.08f
    prevBass = 0f
    prevTotal = 0f
    slowFluxAvg = 0.04f
    cooldownSec = 0f
    impactState = 0f
    didTriggerThisWindow = false
  }
}
