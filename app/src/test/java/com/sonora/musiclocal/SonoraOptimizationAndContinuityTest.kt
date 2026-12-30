package com.sonora.musiclocal

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.sonora.contract.EstimatedMusicSegment
import com.sonora.contract.SonoraSystemCompatibility
import com.sonora.contract.SonoraSystemContract
import com.sonora.musiclocal.data.local.preferences.AudioEnhancementSettings
import com.sonora.musiclocal.data.local.preferences.MediaContinuityState
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer
import com.sonora.musiclocal.player.SonoraAudioProcessor
import com.sonora.musiclocal.player.analysis.AudioAnalysisEngine
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.system.SonoraSystemManager
import com.sonora.musiclocal.ui.components.EffectRenderState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(UnstableApi::class)
class SonoraOptimizationAndContinuityTest {

  @Test
  fun sonoraSystemManagerReadsV2SnapshotAndStaysBackwardsCompatibleWithV1() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = SonoraSystemManager(context)
    val compatible =
      SonoraSystemCompatibility.evaluate(
        isInstalled = true,
        installedVersionCode = 2L,
        installedVersionName = "2.0.0",
        installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
        isSignatureValid = true,
      )
    manager.applySimulatedReportForTest(compatible)

    val v2 = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE)
    v2[SonoraSystemContract.SNAPSHOT_IDX_BASS] = 0.72f
    v2[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM_PATTERN] = 0.65f
    v2[SonoraSystemContract.SNAPSHOT_IDX_INTENSITY_DELTA] = 0.42f
    v2[SonoraSystemContract.SNAPSHOT_IDX_ANTICIPATION] = 0.58f
    v2[SonoraSystemContract.SNAPSHOT_IDX_BASS_PATTERN] = 0.61f
    v2[SonoraSystemContract.SNAPSHOT_IDX_MID_PATTERN] = 0.44f
    v2[SonoraSystemContract.SNAPSHOT_IDX_HIGH_PATTERN] = 0.39f
    v2[SonoraSystemContract.SNAPSHOT_IDX_SEGMENT_CODE] = EstimatedMusicSegment.CHORUS.code.toFloat()

    manager.applyVideoSnapshotForTest(v2, active = true)
    val out = MusicalFeatureState()
    assertTrue(manager.readVideoAudioFeaturesInto(out))
    assertEquals(0.72f, out.bass, 0.001f)
    assertEquals(0.65f, out.rhythmPattern, 0.001f)
    assertEquals(0.42f, out.intensityDelta, 0.001f)
    assertEquals(0.58f, out.beatAnticipation, 0.001f)
    assertEquals(EstimatedMusicSegment.CHORUS, out.estimatedSegment)

    // v1 snapshot (50 floats) resets v2 intelligence fields gracefully
    val v1 = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_SIZE)
    v1[SonoraSystemContract.SNAPSHOT_IDX_BASS] = 0.51f
    manager.applyVideoSnapshotForTest(v1, active = true)
    assertTrue(manager.readVideoAudioFeaturesInto(out))
    assertEquals(0.51f, out.bass, 0.001f)
    assertEquals(0f, out.rhythmPattern, 0.001f)
    assertEquals(EstimatedMusicSegment.UNKNOWN, out.estimatedSegment)

    manager.dispose()
  }

  @Test
  fun audioProcessorSupportsEnhancementGainsAndPreservesBypass() {
    val processor = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    val format = AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
    processor.configure(format)
    processor.flush()
    processor.applyConfig(SongAudioConfig.defaultFor(1L), immediate = true)
    processor.setEnhancementGains(normalizationGain = 1.0f, crossfadeGain = 1.0f, immediate = true)

    val input = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
    input.putShort(1000).putShort(-1000).putShort(2000).putShort(-2000)
    input.flip()
    processor.queueInput(input)
    val bypassOut = processor.output
    assertEquals(1000.toShort(), bypassOut.getShort())
    assertEquals((-1000).toShort(), bypassOut.getShort())

    // Applying crossfade gain of 0.5 scales output smoothly without clipping
    processor.setEnhancementGains(normalizationGain = 1.0f, crossfadeGain = 0.5f, immediate = true)
    input.rewind()
    processor.queueInput(input)
    val fadedOut = processor.output
    val sample = fadedOut.getShort().toInt()
    assertTrue("Expected attenuated sample ~500, got $sample", abs(sample - 500) <= 5)
  }

  @Test
  fun audioEnhancementAndContinuityModelsClampAndParseSafely() {
    val settings = AudioEnhancementSettings(crossfadeMs = 99_999, playbackSpeed = 5.0f).clamped()
    assertEquals(10_000, settings.crossfadeMs)
    assertEquals(2.0f, settings.playbackSpeed, 0.001f)

    val emptyContinuity = MediaContinuityState()
    assertFalse(emptyContinuity.hasResumableTrack)
    assertTrue(emptyContinuity.queueIds().isEmpty())

    val validContinuity =
      MediaContinuityState(
        lastSongId = 10L,
        lastSongUri = "content://media/audio/10",
        lastPositionMs = 45_000L,
        lastDurationMs = 180_000L,
        lastQueueIdsCsv = "10, 11, bad, 12",
      )
    assertTrue(validContinuity.hasResumableTrack)
    assertEquals(listOf(10L, 11L, 12L), validContinuity.queueIds())
  }

  @Test
  fun audioAnalysisEngineIntegratesSharedIntelligenceAndEffectStateNormalFields() {
    val engine = AudioAnalysisEngine()
    engine.configure(44_100)
    engine.updateTrackProgress(positionMs = 60_000L, durationMs = 180_000L)
    val state = MusicalFeatureState()
    for (w in 0 until 20) {
      for (i in 0 until 512) {
        val t = (w * 512 + i).toDouble() / 44_100.0
        val sample = (sin(2.0 * Math.PI * 110.0 * t) * 0.65 + sin(2.0 * Math.PI * 440.0 * t) * 0.30).toFloat()
        engine.feedMonoSample(sample)
      }
      engine.flushWindowForTest()
    }
    engine.readInto(state)
    assertTrue("Expected positive energy after active PCM windows, got ${state.energy}", state.energy > 0.05f)
    assertTrue(state.rhythmPattern in 0f..1f)
    assertTrue(state.beatAnticipation in 0f..1f)

    val renderState = EffectRenderState()
    renderState.normalX = 0.6f
    renderState.normalY = -0.8f
    assertEquals(0.6f, renderState.normalX, 0.0001f)
    assertEquals(-0.8f, renderState.normalY, 0.0001f)
  }
}
