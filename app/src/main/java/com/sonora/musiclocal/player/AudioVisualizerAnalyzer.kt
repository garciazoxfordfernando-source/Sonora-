package com.sonora.musiclocal.player

import com.sonora.musiclocal.player.analysis.AudioAnalysisEngine
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reusable legacy-compatible frame snapshot filled by [AudioVisualizerAnalyzer.readInto].
 * Also carries the richer [features] snapshot so new and existing consumers share one engine.
 */
class AudioVisualFrameBuffer(
  val segmentCount: Int = AudioVisualizerAnalyzer.SEGMENT_COUNT,
) {
  var bass: Float = 0f
  var mid: Float = 0f
  var high: Float = 0f
  var overall: Float = 0f
  var beat: Float = 0f
  val segments: FloatArray = FloatArray(segmentCount)
  val features: MusicalFeatureState = MusicalFeatureState(segmentCount)

  fun clear() {
    bass = 0f
    mid = 0f
    high = 0f
    overall = 0f
    beat = 0f
    segments.fill(0f)
    features.clear()
  }
}

/**
 * Bridge between Sonora's internal ExoPlayer [SonoraAudioProcessor] and the shared
 * [AudioAnalysisEngine]. Tracks active visual observers so zero CPU is wasted when no visual
 * surface is mounted.
 */
@Singleton
class AudioVisualizerAnalyzer @Inject constructor(
  val analysisEngine: AudioAnalysisEngine,
) {
  /** Convenience constructor for unit tests outside Hilt. */
  constructor() : this(AudioAnalysisEngine())

  companion object {
    const val SEGMENT_COUNT = 24
  }

  @Volatile private var internalObserving: Boolean = false
  @Volatile private var overlayObserving: Boolean = false
  @Volatile private var previewObserving: Boolean = false
  @Volatile private var dynamicLightObserving: Boolean = false
  @Volatile private var directObserving: Boolean = false

  var isObserving: Boolean
    get() =
      internalObserving ||
        overlayObserving ||
        previewObserving ||
        dynamicLightObserving ||
        directObserving
    set(value) {
      directObserving = value
    }

  fun setInternalObserving(observing: Boolean) {
    internalObserving = observing
    if (!isObserving) {
      softReset()
    }
  }

  fun setOverlayObserving(observing: Boolean) {
    overlayObserving = observing
    if (!isObserving) {
      softReset()
    }
  }

  fun setPreviewObserving(observing: Boolean) {
    previewObserving = observing
    if (!isObserving) {
      softReset()
    }
  }

  fun setDynamicLightObserving(observing: Boolean) {
    dynamicLightObserving = observing
    if (!isObserving) {
      softReset()
    }
  }

  fun isInternalObserving(): Boolean = internalObserving

  fun isOverlayObserving(): Boolean = overlayObserving

  fun isPreviewObserving(): Boolean = previewObserving

  fun isDynamicLightObserving(): Boolean = dynamicLightObserving

  fun configure(sampleRateHz: Int) {
    analysisEngine.configure(sampleRateHz)
  }

  fun updateTrackProgress(positionMs: Long, durationMs: Long) {
    analysisEngine.updateTrackProgress(positionMs, durationMs)
  }

  fun onTrackChanged() {
    analysisEngine.onTrackChanged()
  }

  /**
   * Feeds a single mono sample in [-1f, 1f] directly from Sonora's PCM audio stream.
   * Zero allocations, safe on the audio thread.
   */
  fun feedMonoSample(sample: Float) {
    if (!isObserving) return
    analysisEngine.feedMonoSample(sample)
  }

  fun readInto(out: AudioVisualFrameBuffer) {
    analysisEngine.readInto(out.features)
    out.bass = out.features.bass
    out.mid = out.features.mid
    out.high = out.features.high
    out.overall = out.features.overall
    out.beat = out.features.impact
    val n = minOf(out.segmentCount, out.features.segmentCount)
    for (i in 0 until n) {
      out.segments[i] = out.features.segments[i]
    }
  }

  fun readFeaturesInto(out: MusicalFeatureState) {
    analysisEngine.readInto(out)
  }

  fun softReset() {
    analysisEngine.softReset()
  }

  fun reset() {
    analysisEngine.reset()
  }

  internal fun flushWindowForTest() {
    analysisEngine.flushWindowForTest()
  }

  fun sampleRate(): Int = analysisEngine.sampleRate()
}
