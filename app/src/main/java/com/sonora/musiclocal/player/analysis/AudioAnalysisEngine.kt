package com.sonora.musiclocal.player.analysis

import com.sonora.contract.AudioVisualizationIntelligence
import com.sonora.contract.EstimatedMusicSegment
import com.sonora.musiclocal.domain.model.SongPhase
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared real-time musical analysis engine fed exclusively by Sonora's internal ExoPlayer
 * [com.sonora.musiclocal.player.SonoraAudioProcessor] PCM stream.
 *
 * Orchestrates:
 * - [FrequencyAnalyzer] (12 log-spaced acoustic bands + macro bass/mid/high + vocal/flank)
 * - [VocalActivityDetector] (formant dominance + syllabic modulation + ZCR + drum suppression)
 * - [BeatDetector] (dual-band onset flux with refractory cooldown)
 * - [TempoEstimator] (octave-folded IOI BPM + beat phase + rhythmic drive)
 * - [MelodyFeatureAnalyzer] (harmonic centroid + contour motion)
 * - [MusicalTransitionDetector] (section shifts + intro/active/ending fade phase)
 *
 * Zero heap allocations on the audio thread. Zero microphone or AudioPlaybackCapture usage.
 */
@Singleton
class AudioAnalysisEngine @Inject constructor() {
  companion object {
    const val SEGMENT_COUNT = AudioVisualizerAnalyzer.SEGMENT_COUNT
    private const val MIN_ADAPTIVE_FLOOR = 0.14f
    private const val MAX_ADAPTIVE_PEAK = 1.0f
  }

  private val frequencyAnalyzer = FrequencyAnalyzer()
  private val vocalDetector = VocalActivityDetector()
  private val beatDetector = BeatDetector()
  private val tempoEstimator = TempoEstimator()
  private val melodyAnalyzer = MelodyFeatureAnalyzer()
  private val transitionDetector = MusicalTransitionDetector()
  private val vizIntelligence = AudioVisualizationIntelligence()
  @Volatile private var lastPositionMsHint: Long = -1L
  @Volatile private var lastDurationMsHint: Long = -1L

  private var configuredSampleRate: Int = 44_100
  private var samplesPerWindow: Int = 276
  private var windowSampleCount: Int = 0
  private var adaptivePeak: Float = 0.34f
  private var writeSegmentIndex: Int = 0

  // Lock-free published snapshot values (single producer audio thread -> UI reader)
  @Volatile private var pubBass: Float = 0f
  @Volatile private var pubMid: Float = 0f
  @Volatile private var pubHigh: Float = 0f
  @Volatile private var pubOverall: Float = 0f
  @Volatile private var pubImpact: Float = 0f
  @Volatile private var pubVocals: Float = 0f
  @Volatile private var pubRhythm: Float = 0f
  @Volatile private var pubTempoBpm: Float = 120f
  @Volatile private var pubTempoPhase: Float = 0f
  @Volatile private var pubMelody: Float = 0f
  @Volatile private var pubMelodyPitch: Float = 0.5f
  @Volatile private var pubEnergy: Float = 0f
  @Volatile private var pubTransition: Float = 0f
  @Volatile private var pubSongPhase: SongPhase = SongPhase.SILENCE
  @Volatile private var pubEndingFade: Float = 1f
  @Volatile private var pubRhythmPattern: Float = 0f
  @Volatile private var pubIntensityDelta: Float = 0f
  @Volatile private var pubAnticipation: Float = 0f
  @Volatile private var pubBassPattern: Float = 0f
  @Volatile private var pubMidPattern: Float = 0f
  @Volatile private var pubHighPattern: Float = 0f
  @Volatile private var pubEstimatedSegment: EstimatedMusicSegment = EstimatedMusicSegment.UNKNOWN

  private val pubBands = FloatArray(MusicalFeatureState.BAND_COUNT)
  private val pubSegments = FloatArray(SEGMENT_COUNT)

  fun configure(sampleRateHz: Int) {
    val sr = sampleRateHz.coerceIn(8_000, 192_000)
    configuredSampleRate = sr
    frequencyAnalyzer.configure(sr)
    // ~150 Hz analysis windows (~6.6ms) for crisp real-time responsiveness without wasting CPU
    samplesPerWindow = (sr / 150).coerceIn(64, 1_536)
  }

  fun updateTrackProgress(positionMs: Long, durationMs: Long) {
    lastPositionMsHint = positionMs
    lastDurationMsHint = durationMs
    transitionDetector.updateTrackProgress(positionMs, durationMs)
  }

  fun onTrackChanged() {
    transitionDetector.onTrackChanged()
    beatDetector.reset()
    vocalDetector.reset()
    melodyAnalyzer.reset()
    tempoEstimator.reset()
    vizIntelligence.reset()
    adaptivePeak = 0.32f
    lastPositionMsHint = -1L
    lastDurationMsHint = -1L
  }

  fun feedMonoSample(sample: Float) {
    val clamped = sample.coerceIn(-1f, 1f)
    frequencyAnalyzer.processSample(clamped)
    windowSampleCount++
    if (windowSampleCount >= samplesPerWindow) {
      publishWindow()
    }
  }

  fun flushWindowForTest() {
    if (windowSampleCount > 0) {
      publishWindow()
    }
  }

  private fun publishWindow() {
    val count = windowSampleCount.coerceAtLeast(1)
    val dtSec = (count.toFloat() / configuredSampleRate.coerceAtLeast(8_000)).coerceIn(0.002f, 0.08f)
    windowSampleCount = 0

    // Adaptive gain ceiling so quiet tracks still express musical nuances smoothly
    val rawTotalRms = frequencyAnalyzer.rawWindowTotalRms()
    adaptivePeak =
      if (rawTotalRms > adaptivePeak) {
        (adaptivePeak * 0.72f + rawTotalRms * 0.28f).coerceAtMost(MAX_ADAPTIVE_PEAK)
      } else {
        (adaptivePeak * 0.995f + MIN_ADAPTIVE_FLOOR * 0.005f).coerceAtLeast(MIN_ADAPTIVE_FLOOR)
      }
    val scale = 1f / adaptivePeak.coerceAtLeast(MIN_ADAPTIVE_FLOOR)

    val zc = frequencyAnalyzer.flushWindow(scale)
    val zcrHz = (zc.toFloat() * 0.5f) / dtSec

    val normBass = (frequencyAnalyzer.rawBass * 1.15f).coerceIn(0f, 1f)
    val normMid = (frequencyAnalyzer.rawMid * 1.45f).coerceIn(0f, 1f)
    val normHigh = (frequencyAnalyzer.rawHigh * 1.95f).coerceIn(0f, 1f)
    val normTotal = (frequencyAnalyzer.rawTotal * 1.25f).coerceIn(0f, 1f)

    // 1. Impacts / beats
    val impact = beatDetector.update(normBass, normTotal, dtSec)

    // 2. Vocal activity (distinct from flat mid energy)
    val vocals =
      vocalDetector.update(
        vocalBandEnergy = frequencyAnalyzer.rawVocalBand * 1.45f,
        flankBandEnergy = frequencyAnalyzer.rawFlankBand * 1.25f,
        totalEnergy = normTotal,
        zeroCrossingRateHz = zcrHz,
        percussionSpike = impact,
        windowDtSec = dtSec,
      )

    // 3. Tempo & rhythmic drive
    tempoEstimator.update(beatDetector.didTriggerThisWindow, normTotal, dtSec)

    // 4. Melody & harmonic evolution
    val (melody, pitchNorm) = melodyAnalyzer.update(frequencyAnalyzer.rawBands, normTotal, dtSec)

    // 5. Transitions & song phase / genuine ending fade
    val (transition, phase, fade) = transitionDetector.update(normTotal, vocals, dtSec)

    // 6. Shared visualization intelligence (rhythm repetition, intensity delta, anticipation, band patterns)
    vizIntelligence.update(
      bass = normBass,
      mid = normMid,
      high = normHigh,
      energy = normTotal,
      vocalActivity = vocals,
      impact = impact,
      tempoPhase = tempoEstimator.phase,
      dtSecRaw = dtSec,
      positionMs = lastPositionMsHint,
      durationMs = lastDurationMsHint,
    )

    // Directional smoothing (crisp attack, graceful release to avoid jitter)
    pubBass = smooth(pubBass, normBass, 0.44f, 0.14f)
    pubMid = smooth(pubMid, normMid, 0.40f, 0.15f)
    pubHigh = smooth(pubHigh, normHigh, 0.42f, 0.18f)
    pubEnergy = smooth(pubEnergy, normTotal, 0.32f, 0.12f)
    pubOverall = smooth(pubOverall, maxOf(normTotal, vocals * 0.85f), 0.42f, 0.14f)
    pubImpact = impact
    pubVocals = vocals
    pubRhythm = tempoEstimator.rhythmStrength
    pubTempoBpm = tempoEstimator.bpm
    pubTempoPhase = tempoEstimator.phase
    pubMelody = melody
    pubMelodyPitch = pitchNorm
    pubTransition = maxOf(transition, vizIntelligence.transitionStrength)
    pubSongPhase = phase
    pubEndingFade = fade
    pubRhythmPattern = vizIntelligence.rhythmPatternScore
    pubIntensityDelta = vizIntelligence.intensityDelta
    pubAnticipation = vizIntelligence.beatAnticipation
    pubBassPattern = vizIntelligence.bassPatternScore
    pubMidPattern = vizIntelligence.midPatternScore
    pubHighPattern = vizIntelligence.highPatternScore
    pubEstimatedSegment = vizIntelligence.estimatedSegment

    for (i in 0 until MusicalFeatureState.BAND_COUNT) {
      val bandGain =
        when {
          i <= 2 -> 1.20f
          i <= 7 -> 1.55f
          else -> 2.05f
        }
      val target = (frequencyAnalyzer.rawBands[i] * bandGain).coerceIn(0f, 1f)
      pubBands[i] = smooth(pubBands[i], target, 0.48f, 0.17f)
    }

    val slot = writeSegmentIndex
    val bandBlend =
      when (slot % 4) {
        0 -> normBass
        1 -> maxOf(normMid, vocals)
        2 -> normHigh
        else -> melody
      }
    val segTarget = (bandBlend * 0.65f + normTotal * 0.35f).coerceIn(0f, 1f)
    pubSegments[slot] = smooth(pubSegments[slot], segTarget, 0.56f, 0.20f)
    writeSegmentIndex = (slot + 1) % SEGMENT_COUNT
  }

  fun readInto(out: MusicalFeatureState) {
    out.bass = pubBass
    out.mid = pubMid
    out.high = pubHigh
    out.overall = pubOverall
    out.impact = pubImpact
    out.vocalActivity = pubVocals
    out.rhythm = pubRhythm
    out.tempoBpm = pubTempoBpm
    out.tempoPhase = pubTempoPhase
    out.melody = pubMelody
    out.melodyPitchNorm = pubMelodyPitch
    out.energy = pubEnergy
    out.transition = pubTransition
    out.songPhase = pubSongPhase
    out.endingFadeFactor = pubEndingFade
    out.rhythmPattern = pubRhythmPattern
    out.intensityDelta = pubIntensityDelta
    out.beatAnticipation = pubAnticipation
    out.bassPattern = pubBassPattern
    out.midPattern = pubMidPattern
    out.highPattern = pubHighPattern
    out.estimatedSegment = pubEstimatedSegment

    val bn = minOf(out.bandCount, MusicalFeatureState.BAND_COUNT)
    for (i in 0 until bn) {
      out.bands[i] = pubBands[i]
    }
    val sn = minOf(out.segmentCount, SEGMENT_COUNT)
    val head = writeSegmentIndex
    for (i in 0 until sn) {
      out.segments[i] = pubSegments[(head + i) % SEGMENT_COUNT]
    }
  }

  fun softReset() {
    windowSampleCount = 0
    pubBass *= 0.5f
    pubMid *= 0.5f
    pubHigh *= 0.5f
    pubOverall *= 0.5f
    pubEnergy *= 0.5f
    pubImpact = 0f
    pubVocals *= 0.6f
    pubRhythm *= 0.5f
    pubMelody *= 0.5f
    pubTransition *= 0.4f
  }

  fun reset() {
    frequencyAnalyzer.reset()
    vocalDetector.reset()
    beatDetector.reset()
    tempoEstimator.reset()
    melodyAnalyzer.reset()
    transitionDetector.reset()
    vizIntelligence.reset()
    windowSampleCount = 0
    writeSegmentIndex = 0
    adaptivePeak = 0.34f
    lastPositionMsHint = -1L
    lastDurationMsHint = -1L
    pubBass = 0f
    pubMid = 0f
    pubHigh = 0f
    pubOverall = 0f
    pubImpact = 0f
    pubVocals = 0f
    pubRhythm = 0f
    pubTempoBpm = 120f
    pubTempoPhase = 0f
    pubMelody = 0f
    pubMelodyPitch = 0.5f
    pubEnergy = 0f
    pubTransition = 0f
    pubSongPhase = SongPhase.SILENCE
    pubEndingFade = 1f
    pubRhythmPattern = 0f
    pubIntensityDelta = 0f
    pubAnticipation = 0f
    pubBassPattern = 0f
    pubMidPattern = 0f
    pubHighPattern = 0f
    pubEstimatedSegment = EstimatedMusicSegment.UNKNOWN
    pubBands.fill(0f)
    pubSegments.fill(0f)
  }

  fun sampleRate(): Int = configuredSampleRate

  private fun smooth(current: Float, target: Float, attack: Float, release: Float): Float {
    val a = if (target > current) attack else release
    return (current + (target - current) * a).coerceIn(0f, 1f)
  }
}
