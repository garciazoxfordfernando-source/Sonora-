package com.sonora.system

import com.sonora.system.data.PlaybackHistoryEntity
import com.sonora.system.data.SystemVideoEntity
import com.sonora.system.engine.AudioEnhancementEngine
import com.sonora.system.engine.SmartAudioIntelligence
import com.sonora.system.engine.SmartMusicLibrary
import com.sonora.system.engine.SystemVideoClassifier
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonoraSystemIntelligenceTest {

  @Test
  fun smartAudioIntelligenceLabelsResultsAsEstimates() {
    val profile =
      SmartAudioIntelligence.analyze(
        uri = "content://media/audio/1",
        title = "Midnight Synth Remix",
        artist = "Test Artist",
        album = "Club Nights",
        durationMs = 210_000L,
        avgBass = 0.78f,
        avgMid = 0.45f,
        avgHigh = 0.62f,
        avgEnergy = 0.81f,
        tempoBpm = 128f,
        vocalRatio = 0.30f,
        intensityShifts = 6,
      )
    assertTrue(profile.isEstimate)
    assertTrue(profile.estimatedGenre.contains("Electrónica"))
    assertEquals(SmartAudioIntelligence.EnergyLevel.INTENSE, profile.energyLevel)
    assertTrue(profile.predominantInstruments.isNotEmpty())
    assertTrue(profile.estimatedSegments.size >= 4)
    assertTrue(profile.smartTags.contains("Energética"))
    assertTrue(profile.disclaimer.contains("Estimación algorítmica local"))

    val json = SmartAudioIntelligence.toJson(profile)
    assertTrue(json.contains("\"isEstimate\":true"))
    assertTrue(json.contains("\"disclaimer\""))
  }

  @Test
  fun audioEnhancementNormalizationAndCrossfadeRespectLimits() {
    // Quiet track boosted safely without exceeding MAX_NORMALIZATION_GAIN
    val boost = AudioEnhancementEngine.computeNormalizationGain(measuredRms = 0.08f, measuredPeak = 0.25f)
    assertTrue(boost > 1.0f && boost <= AudioEnhancementEngine.MAX_NORMALIZATION_GAIN)

    // Loud track attenuated to protect peak headroom
    val cut = AudioEnhancementEngine.computeNormalizationGain(measuredRms = 0.60f, measuredPeak = 1.2f)
    assertTrue(cut < 1.0f && cut >= AudioEnhancementEngine.MIN_NORMALIZATION_GAIN)

    // Silent input returns safe unity gain
    assertEquals(1.0f, AudioEnhancementEngine.computeNormalizationGain(0f, 0f), 0.001f)

    // Equal-power crossfade preserves energy: out^2 + in^2 ~= 1
    val (fadeOut, fadeIn) = AudioEnhancementEngine.computeCrossfadeGains(0.5f)
    val power = fadeOut * fadeOut + fadeIn * fadeIn
    assertTrue("Expected equal-power ~= 1.0, got $power", abs(power - 1.0f) < 0.02f)

    // Edge gain returns 1.0 in the middle of the track
    assertEquals(1.0f, AudioEnhancementEngine.computeTrackEdgeGain(60_000L, 180_000L, 4_000L), 0.001f)
    assertTrue(AudioEnhancementEngine.computeTrackEdgeGain(500L, 180_000L, 4_000L) < 1.0f)
    assertTrue(AudioEnhancementEngine.computeTrackEdgeGain(179_500L, 180_000L, 4_000L) < 1.0f)

    // Safe playback speed bounds and presets
    assertEquals(AudioEnhancementEngine.MIN_PLAYBACK_SPEED, AudioEnhancementEngine.clampPlaybackSpeed(0.1f), 0.001f)
    assertEquals(AudioEnhancementEngine.MAX_PLAYBACK_SPEED, AudioEnhancementEngine.clampPlaybackSpeed(5.0f), 0.001f)
    assertEquals(1.0f, AudioEnhancementEngine.clampPlaybackSpeed(Float.NaN), 0.001f)
    assertEquals(1.25f, AudioEnhancementEngine.nextPresetSpeed(1.0f), 0.001f)
  }

  @Test
  fun audioEnhancementDetectsLeadingAndTrailingSilence() {
    val sr = 1_000
    val samples = FloatArray(1_000)
    // 200ms leading silence, 500ms tone, 300ms trailing silence
    for (i in 200 until 700) {
      samples[i] = sin(i * 0.25).toFloat() * 0.5f
    }
    val bounds = AudioEnhancementEngine.detectSilenceBounds(samples, sr)
    assertTrue(bounds.hasDetectableAudio)
    assertTrue("Leading silence expected ~200ms, got ${bounds.leadingSilenceMs}", bounds.leadingSilenceMs in 195L..210L)
    assertTrue("Trailing silence expected ~300ms, got ${bounds.trailingSilenceMs}", bounds.trailingSilenceMs in 295L..310L)

    val silent = FloatArray(200)
    assertFalse(AudioEnhancementEngine.detectSilenceBounds(silent, sr).hasDetectableAudio)
  }

  @Test
  fun smartMusicLibraryDetectsDuplicatesIncompleteTagsAndStats() {
    val videos =
      listOf(
        SystemVideoEntity("u1", "Artist - Song (Official).mp4", "video/mp4", 200_000L, 12_000_000L, SystemVideoClassifier.CLASS_MUSIC_VIDEO, 0.9f, false, "ok", 1L),
        SystemVideoEntity("u2", "Artist - Song copy.mp4", "video/mp4", 200_200L, 12_000_000L, SystemVideoClassifier.CLASS_MUSIC_VIDEO, 0.9f, false, "ok", 2L),
        SystemVideoEntity("u3", "Concert Live.mp4", "video/mp4", 420_000L, 50_000_000L, SystemVideoClassifier.CLASS_PROBABLE_MUSIC_VIDEO, 0.7f, true, "ok", 3L),
        SystemVideoEntity("u4", "Corrupted.mp4", "", 0L, 0L, SystemVideoClassifier.CLASS_OTHER_VIDEO, 0.1f, false, "err", 4L),
      )

    val report = SmartMusicLibrary.analyzeLibrary(videos)
    assertEquals(4, report.totalItems)
    assertEquals(1, report.duplicateCount)
    assertEquals(1, report.unreadableOrIncomplete.size)
    assertEquals("u4", report.unreadableOrIncomplete.first().uri)
    assertTrue(SmartMusicLibrary.generateVideoTags(videos[2]).contains("En vivo"))
    assertTrue(SmartMusicLibrary.generateVideoTags(videos[2]).contains("Larga duración"))
    assertTrue(SmartMusicLibrary.generateVideoTags(videos[2]).contains("Manual"))

    val history =
      listOf(
        PlaybackHistoryEntity(1, "u1", "Song", "VIDEO", 100L, 190_000L, completed = true),
        PlaybackHistoryEntity(2, "u1", "Song", "VIDEO", 200L, 60_000L, completed = false),
        PlaybackHistoryEntity(3, "u3", "Concert", "VIDEO", 300L, 420_000L, completed = true),
      )
    val stats = SmartMusicLibrary.computePlaybackStats(history)
    assertEquals(3, stats.totalPlays)
    assertEquals(2, stats.completedPlays)
    assertEquals(670_000L, stats.totalListeningMs)
    assertEquals("u1", stats.mostPlayedUri)
    assertEquals(2, stats.mostPlayedCount)
  }
}
