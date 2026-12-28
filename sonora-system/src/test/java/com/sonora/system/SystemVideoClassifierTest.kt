package com.sonora.system

import com.sonora.system.engine.SystemVideoClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemVideoClassifierTest {

  @Test
  fun `mp4 extension alone does not classify file as music video`() {
    val res = SystemVideoClassifier.classifyBySignals(
      uriString = "content://media/1",
      displayName = "VID_20260101_001.mp4",
      mimeType = "video/mp4",
      durationMs = 15_000L,
      sizeBytes = 5_000_000L,
      hasAudioTrack = true,
    )
    assertEquals(SystemVideoClassifier.CLASS_OTHER_VIDEO, res.classification)
  }

  @Test
  fun `official music video with artist metadata and song duration is classified as music video`() {
    val res = SystemVideoClassifier.classifyBySignals(
      uriString = "content://media/2",
      displayName = "Aurora - Night Pulse (Official Music Video).mp4",
      mimeType = "video/mp4",
      durationMs = 215_000L,
      sizeBytes = 42_000_000L,
      hasAudioTrack = true,
      hasArtistMetadata = true,
      audioBitrateBps = 192_000,
    )
    assertEquals(SystemVideoClassifier.CLASS_MUSIC_VIDEO, res.classification)
    assertTrue(res.confidenceScore >= 0.58f)
  }

  @Test
  fun `video without audio track is always classified as other video`() {
    val res = SystemVideoClassifier.classifyBySignals(
      uriString = "content://media/3",
      displayName = "Artist - Official Video.mp4",
      mimeType = "video/mp4",
      durationMs = 210_000L,
      sizeBytes = 25_000_000L,
      hasAudioTrack = false,
      hasArtistMetadata = true,
    )
    assertEquals(SystemVideoClassifier.CLASS_OTHER_VIDEO, res.classification)
  }
}
