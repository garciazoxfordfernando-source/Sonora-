package com.sonora.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVisualizationIntelligenceTest {

  @Test
  fun silenceRemainsSilentWithZeroedPatterns() {
    val intel = AudioVisualizationIntelligence()
    repeat(30) {
      intel.update(
        bass = 0.0f,
        mid = 0.0f,
        high = 0.0f,
        energy = 0.005f,
        vocalActivity = 0.0f,
        impact = 0.0f,
        tempoPhase = 0.0f,
        dtSecRaw = 0.04f,
        positionMs = 0L,
        durationMs = 180_000L,
      )
    }
    assertTrue(intel.isSilent)
    assertEquals(0f, intel.beatAnticipation, 0.001f)
    assertEquals(0f, intel.bassPatternScore, 0.001f)
    assertEquals(0f, intel.midPatternScore, 0.001f)
    assertEquals(0f, intel.highPatternScore, 0.001f)
  }

  @Test
  fun detectsIntensityJumpAndTransition() {
    val intel = AudioVisualizationIntelligence()
    repeat(20) {
      intel.update(
        bass = 0.15f,
        mid = 0.15f,
        high = 0.12f,
        energy = 0.16f,
        vocalActivity = 0.1f,
        impact = 0.05f,
        tempoPhase = 0.2f,
        dtSecRaw = 0.05f,
        positionMs = 20_000L,
        durationMs = 180_000L,
      )
    }
    repeat(10) {
      intel.update(
        bass = 0.90f,
        mid = 0.78f,
        high = 0.72f,
        energy = 0.92f,
        vocalActivity = 0.5f,
        impact = 0.80f,
        tempoPhase = 0.9f,
        dtSecRaw = 0.05f,
        positionMs = 60_000L,
        durationMs = 180_000L,
      )
    }
    assertFalse(intel.isSilent)
    assertTrue("Expected positive intensity delta, got ${intel.intensityDelta}", intel.intensityDelta > 0.25f)
    assertTrue("Expected transition strength > 0.2, got ${intel.transitionStrength}", intel.transitionStrength > 0.2f)
    assertTrue("Expected beat anticipation > 0.2, got ${intel.beatAnticipation}", intel.beatAnticipation > 0.2f)
    assertEquals(EstimatedMusicSegment.CHORUS, intel.estimatedSegment)
  }

  @Test
  fun detectsPeriodicRhythmAndBandPatterns() {
    val intel = AudioVisualizationIntelligence()
    for (i in 0 until 64) {
      val onBeat = (i % 6) == 0
      val b = if (onBeat) 0.92f else 0.22f
      val m = if ((i % 6) == 3) 0.75f else 0.25f
      val h = if ((i % 2) == 0) 0.65f else 0.20f
      val phase = (i % 6) / 6f
      intel.update(
        bass = b,
        mid = m,
        high = h,
        energy = if (onBeat) 0.78f else 0.35f,
        vocalActivity = 0.3f,
        impact = if (onBeat) 0.88f else 0.05f,
        tempoPhase = phase,
        dtSecRaw = 0.04f,
        positionMs = 45_000L + i * 40L,
        durationMs = 180_000L,
      )
    }
    assertTrue("Expected rhythmPatternScore > 0.25, got ${intel.rhythmPatternScore}", intel.rhythmPatternScore > 0.25f)
    assertTrue("Expected bassPatternScore > 0.2, got ${intel.bassPatternScore}", intel.bassPatternScore > 0.2f)
    assertTrue("Expected highPatternScore > 0.2, got ${intel.highPatternScore}", intel.highPatternScore > 0.2f)
  }

  @Test
  fun estimatesIntroAndOutroAndWritesSnapshotV2() {
    val intel = AudioVisualizationIntelligence()
    repeat(12) {
      intel.update(0.25f, 0.25f, 0.2f, 0.30f, 0.1f, 0.1f, 0.3f, 0.05f, positionMs = 5_000L, durationMs = 200_000L)
    }
    assertEquals(EstimatedMusicSegment.INTRO, intel.estimatedSegment)

    repeat(15) {
      intel.update(0.8f, 0.7f, 0.6f, 0.82f, 0.6f, 0.5f, 0.8f, 0.05f, positionMs = 95_000L, durationMs = 200_000L)
    }
    repeat(20) {
      intel.update(0.18f, 0.16f, 0.12f, 0.18f, 0.05f, 0.05f, 0.1f, 0.05f, positionMs = 188_000L, durationMs = 200_000L)
    }
    assertEquals(EstimatedMusicSegment.OUTRO, intel.estimatedSegment)

    val snapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE)
    intel.writeToSnapshotV2(snapshot)
    assertEquals(EstimatedMusicSegment.OUTRO.code.toFloat(), snapshot[SonoraSystemContract.SNAPSHOT_IDX_SEGMENT_CODE], 0.001f)
    assertEquals(0f, snapshot[SonoraSystemContract.SNAPSHOT_IDX_IS_SILENT], 0.001f)

    // Backwards-compatible v1 snapshot of length 50 must be ignored safely without throwing
    val v1Snapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_SIZE)
    intel.writeToSnapshotV2(v1Snapshot)

    intel.reset()
    assertTrue(intel.isSilent)
    assertEquals(EstimatedMusicSegment.UNKNOWN, intel.estimatedSegment)
  }

  @Test
  fun contractCapabilitiesIncludeNewV2Capabilities() {
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_SMART_AUDIO_INTELLIGENCE))
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_AUDIO_ENHANCEMENT))
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_SMART_LIBRARY))
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_INTELLIGENCE_DB))
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_VISUALIZATION_INTELLIGENCE))
    assertTrue(SonoraSystemContract.ALL_CAPABILITIES.contains(SonoraSystemContract.CAPABILITY_MEDIA_CONTINUITY))
  }
}
