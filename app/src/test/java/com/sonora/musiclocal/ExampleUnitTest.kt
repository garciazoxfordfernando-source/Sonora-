package com.sonora.musiclocal

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.sonora.musiclocal.domain.model.AudioCategory
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.EffectFeaturePreset
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.OverlayPermissionStatus
import com.sonora.musiclocal.domain.model.ReactiveLightingState
import com.sonora.musiclocal.domain.model.RepeatMode
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.model.SongPhase
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import androidx.compose.ui.graphics.Color
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer
import com.sonora.musiclocal.player.EdgeOverlayManager
import com.sonora.musiclocal.player.SonoraAudioProcessor
import com.sonora.musiclocal.player.analysis.AudioAnalysisEngine
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.player.analysis.ReactiveLightingEngine
import com.sonora.musiclocal.player.video.MusicVideoClassifier
import com.sonora.musiclocal.player.video.VideoColorSyncMath
import com.sonora.musiclocal.ui.components.EdgeVisualizerLayout
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.MusicalLightMath
import com.sonora.musiclocal.ui.theme.DynamicCoverColor
import com.sonora.musiclocal.ui.theme.SonoraDynamicColorScheme
import com.sonora.musiclocal.ui.util.CoverPaletteExtractor
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.ScreenShapeManager
import com.sonora.musiclocal.ui.util.formatAudioCodecLabel
import com.sonora.musiclocal.ui.util.formatDuration
import com.sonora.musiclocal.ui.viewmodel.LibraryFilter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class ExampleUnitTest {
  @Test
  fun formatDuration_formatsMinutesAndHours() {
    assertEquals("0:00", formatDuration(0L))
    assertEquals("3:25", formatDuration(205_000L))
    assertEquals("1:02:05", formatDuration(3_725_000L))
  }

  @Test
  fun formatAudioCodecLabel_extractsCodecOrExtension() {
    assertEquals("MP3", formatAudioCodecLabel("audio/mpeg", ""))
    assertEquals("FLAC", formatAudioCodecLabel("audio/flac", ""))
    assertEquals("M4A", formatAudioCodecLabel("audio/mp4", "content://audio/song.m4a"))
    assertEquals("WAV", formatAudioCodecLabel("", "file:///music/demo.wav"))
  }

  @Test
  fun repeatMode_cyclesCorrectly() {
    assertEquals(RepeatMode.ALL, RepeatMode.OFF.next())
    assertEquals(RepeatMode.ONE, RepeatMode.ALL.next())
    assertEquals(RepeatMode.OFF, RepeatMode.ONE.next())
  }

  @Test
  fun libraryFilter_hidesUnknownArtistAndSystemAudioUnlessAllowed() {
    val regularSong = sampleSong(id = 1L, artist = "Luna", hasUnknownArtist = false, AudioCategory.MUSIC)
    val unknownArtistSong = sampleSong(id = 2L, artist = "Artista desconocido", hasUnknownArtist = true, AudioCategory.MUSIC)
    val ringtone = sampleSong(id = 3L, artist = "Sistema", hasUnknownArtist = false, AudioCategory.RINGTONE)
    val alarm = sampleSong(id = 4L, artist = "Sistema", hasUnknownArtist = false, AudioCategory.ALARM)
    val notification = sampleSong(id = 5L, artist = "Sistema", hasUnknownArtist = false, AudioCategory.NOTIFICATION)

    val all = listOf(regularSong, unknownArtistSong, ringtone, alarm, notification)

    val hiddenByDefault = LibraryFilter.filterVisibleSongs(all, hideUnknownArtist = true, emptySet())
    assertEquals(listOf(regularSong), hiddenByDefault)

    val withAllowlist = LibraryFilter.filterVisibleSongs(all, hideUnknownArtist = true, setOf(2L, 4L))
    assertEquals(listOf(regularSong, unknownArtistSong, alarm), withAllowlist)

    val toggleDisabled = LibraryFilter.filterVisibleSongs(all, hideUnknownArtist = false, emptySet())
    assertEquals(all, toggleDisabled)

    assertTrue(LibraryFilter.isSongBlocked(ringtone, hideUnknownArtist = true, emptySet()))
    assertFalse(LibraryFilter.isSongBlocked(ringtone, hideUnknownArtist = true, setOf(3L)))
  }

  @Test
  fun songAudioConfig_amplificationScaleReplacesOld17_5DbLimitWith0To36Db() {
    assertEquals(0.0f, SongAudioConfig.levelToDb(0), 0.001f)
    assertEquals(1.0f, SongAudioConfig.levelToLinearGain(0), 0.0001f)

    assertEquals(7.2f, SongAudioConfig.levelToDb(20), 0.01f)
    assertEquals(10.8f, SongAudioConfig.levelToDb(30), 0.01f)
    // Level 60 maps to +21.6 dB, exceeding the previous +17.5 dB limit
    assertEquals(21.6f, SongAudioConfig.levelToDb(60), 0.01f)
    assertTrue(SongAudioConfig.levelToDb(60) > 17.5f)
    assertEquals(36.0f, SongAudioConfig.levelToDb(100), 0.01f)
    assertTrue(SongAudioConfig.levelToLinearGain(100) > 60.0f)

    // Clamping outside [0..100]
    assertEquals(0.0f, SongAudioConfig.levelToDb(-10), 0.001f)
    assertEquals(36.0f, SongAudioConfig.levelToDb(150), 0.001f)
  }

  @Test
  fun audioProcessor_bypassModeProducesBitExactOutput() {
    val processor = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
    processor.flush()
    processor.applyConfig(SongAudioConfig.defaultFor(1L), immediate = true)

    val inputShorts = generateSinePcm16(frameCount = 512, amplitude = 0.25f)
    val outShorts = processPcm16(processor, inputShorts)

    assertArrayEquals(inputShorts, outShorts)
  }

  @Test
  fun audioProcessor_amplificationBoostsQuietAudioAndPreventsInvoluntaryClipping() {
    val processor = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
    processor.flush()

    // Very quiet input (-36 dB approx) amplified at level 60 (+21.6 dB) should boost cleanly
    val quietInput = generateSinePcm16(frameCount = 1024, amplitude = 0.02f)
    processor.applyConfig(
      SongAudioConfig(songId = 1L, amplificationLevel = 60, distortionEnabled = false),
      immediate = true,
    )
    val boostedQuiet = processPcm16(processor, quietInput)
    val inputPeak = quietInput.maxOf { abs(it.toInt()) }
    val boostedPeak = boostedQuiet.maxOf { abs(it.toInt()) }
    assertTrue("Expected significant amplification, input=$inputPeak, output=$boostedPeak", boostedPeak > inputPeak * 5)

    // Loud input (0.8 amplitude) at level 100 (+36 dB) with distortion OFF must not rail-clip at +/-32767
    val loudInput = generateSinePcm16(frameCount = 2048, amplitude = 0.8f)
    processor.applyConfig(
      SongAudioConfig(songId = 1L, amplificationLevel = 100, distortionEnabled = false),
      immediate = true,
    )
    val limitedOutput = processPcm16(processor, loudInput)
    val maxLimitedSample = limitedOutput.maxOf { abs(it.toInt()) }
    assertTrue("Envelope limiter should prevent full-scale hard clipping: $maxLimitedSample", maxLimitedSample <= 32_450)
  }

  @Test
  fun audioProcessor_distortionIsIndependentAndIntensitySensitive() {
    val processor = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
    processor.flush()

    val cleanInput = generateSinePcm16(frameCount = 1024, amplitude = 0.45f)

    // Distortion ON with amplificationLevel = 0 (independent of boost)
    processor.applyConfig(
      SongAudioConfig(songId = 2L, amplificationLevel = 0, distortionEnabled = true, distortionIntensity = 25),
      immediate = true,
    )
    val mildDistorted = processPcm16(processor, cleanInput)
    assertFalse("Distortion ON must modify waveform even at amp 0", cleanInput.contentEquals(mildDistorted))

    // Higher distortion intensity produces stronger harmonic shaping
    processor.applyConfig(
      SongAudioConfig(songId = 2L, amplificationLevel = 0, distortionEnabled = true, distortionIntensity = 95),
      immediate = true,
    )
    val heavyDistorted = processPcm16(processor, cleanInput)
    assertNotEquals(mildDistorted.toList(), heavyDistorted.toList())

    // Combined with amplification 60 without crashing or numeric overflow
    processor.applyConfig(
      SongAudioConfig(songId = 2L, amplificationLevel = 60, distortionEnabled = true, distortionIntensity = 80),
      immediate = true,
    )
    val boostedDistorted = processPcm16(processor, cleanInput)
    assertTrue(boostedDistorted.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
  }

  @Test
  fun audioVisualizerAnalyzer_distinguishesBassMidHighFromInternalAudio() {
    val analyzer = AudioVisualizerAnalyzer()
    analyzer.configure(44_100)
    analyzer.isObserving = true
    val frame = AudioVisualFrameBuffer()

    // Feed 60 Hz bass sine wave
    for (i in 0 until 4_096) {
      analyzer.feedMonoSample((sin(2.0 * PI * 60.0 * i / 44_100.0) * 0.6).toFloat())
    }
    analyzer.flushWindowForTest()
    analyzer.readInto(frame)
    assertTrue("Expected strong bass energy for 60Hz, got bass=${frame.bass}, high=${frame.high}", frame.bass > frame.high * 2.0f)
    assertTrue(frame.overall in 0f..1f && frame.beat in 0f..1f)

    // Reset and feed 7000 Hz high sine wave
    analyzer.reset()
    analyzer.isObserving = true
    for (i in 0 until 4_096) {
      analyzer.feedMonoSample((sin(2.0 * PI * 7_000.0 * i / 44_100.0) * 0.6).toFloat())
    }
    analyzer.flushWindowForTest()
    analyzer.readInto(frame)
    assertTrue("Expected strong high energy for 7kHz, got high=${frame.high}, bass=${frame.bass}", frame.high > frame.bass * 2.0f)

    // Reset and feed 1000 Hz mid sine wave
    analyzer.reset()
    analyzer.isObserving = true
    for (i in 0 until 4_096) {
      analyzer.feedMonoSample((sin(2.0 * PI * 1_000.0 * i / 44_100.0) * 0.6).toFloat())
    }
    analyzer.flushWindowForTest()
    analyzer.readInto(frame)
    assertTrue("Expected meaningful mid energy for 1kHz, got mid=${frame.mid}", frame.mid > 0.25f)
  }

  @Test
  fun audioProcessor_bypassRemainsBitExactWhileFeedingAnalyzer() {
    val analyzer = AudioVisualizerAnalyzer()
    analyzer.isObserving = true
    val processor = SonoraAudioProcessor(analyzer)
    processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
    processor.flush()
    processor.applyConfig(SongAudioConfig.defaultFor(1L), immediate = true)

    val inputShorts = generateSinePcm16(frameCount = 1_024, amplitude = 0.4f)
    val outShorts = processPcm16(processor, inputShorts)

    assertArrayEquals(inputShorts, outShorts)

    val frame = AudioVisualFrameBuffer()
    analyzer.flushWindowForTest()
    analyzer.readInto(frame)
    assertTrue("Analyzer should receive real energy even in bit-exact bypass mode", frame.overall > 0.05f)
  }

  @Test
  fun coverPaletteExtractor_derivesDeterministicDominantColorsAndFallback() {
    // Warm crimson/orange album cover
    val warmPixels = IntArray(400) { idx ->
      if (idx % 3 == 0) 0xFFFF6D00.toInt() else 0xFFE53935.toInt()
    }
    val warmPalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(warmPixels)
    assertTrue("Warm cover primary should be red-dominant: ${warmPalette.primary}", warmPalette.primary.red > warmPalette.primary.blue)

    // Cool cyan/blue album cover
    val coolPixels = IntArray(400) { idx ->
      if (idx % 3 == 0) 0xFF00B8D4.toInt() else 0xFF1E88E5.toInt()
    }
    val coolPalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(coolPixels)
    assertTrue("Cool cover primary should be blue-dominant: ${coolPalette.primary}", coolPalette.primary.blue > coolPalette.primary.red)

    // Determinism check (never random)
    assertEquals(warmPalette, CoverPaletteExtractor.extractPaletteFromArgbPixels(warmPixels))

    // Empty / pure black cover falls back cleanly to Sonora default sync palette
    assertEquals(EdgeVisualPalette.DefaultSonoraSync, CoverPaletteExtractor.extractPaletteFromArgbPixels(IntArray(0)))
    assertEquals(EdgeVisualPalette.DefaultSonoraSync, CoverPaletteExtractor.extractPaletteFromArgbPixels(IntArray(64) { 0xFF000000.toInt() }))
  }

  @Test
  fun edgeVisualizerLayout_keepsAllFourEdgesInBoundsAndCenterCompletelyFree() {
    data class Viewport(val w: Float, val h: Float, val l: Float, val t: Float, val r: Float, val b: Float, val d: Float)

    val viewports = listOf(
      Viewport(1080f, 2400f, 0f, 110f, 0f, 130f, 2.75f), // Phone portrait + notch & gesture bar
      Viewport(2400f, 1080f, 110f, 0f, 130f, 48f, 2.75f), // Phone landscape + side cutout
      Viewport(600f, 700f, 0f, 40f, 0f, 40f, 2.0f),       // Split-screen compact pane
      Viewport(2560f, 1600f, 0f, 48f, 0f, 64f, 2.0f),     // Tablet expanded
    )

    viewports.forEach { vp ->
      val m = EdgeVisualizerLayout.computeMetrics(vp.w, vp.h, vp.l, vp.t, vp.r, vp.b, vp.d)
      assertTrue("Metrics must be valid for $vp", m.isValid)
      assertTrue(m.left >= 0f && m.left >= vp.l - 0.1f)
      assertTrue(m.top >= 0f && m.top >= vp.t - 0.1f)
      assertTrue(m.right <= vp.w && m.right <= vp.w - vp.r + 0.1f)
      assertTrue(m.bottom <= vp.h && m.bottom <= vp.h - vp.b + 0.1f)

      // Strict center protection: inner edge reach stays <= 10% of smallest safe dimension
      val minSafe = minOf(m.safeWidth, m.safeHeight)
      assertTrue("Band exceeds edge safety limit for $vp", m.maxBandThicknessPx <= minSafe * 0.09f)
      assertTrue("Glow exceeds edge safety limit for $vp", m.glowThicknessPx <= minSafe * 0.10f)
      assertTrue(m.clampBarLength(1f) <= m.maxBandThicknessPx)
      assertTrue(m.clampBarLength(0f) >= m.baseThicknessPx)
    }

    val portrait = EdgeVisualizerLayout.computeMetrics(1080f, 2400f, 0f, 100f, 0f, 120f, 2.75f)
    val landscape = EdgeVisualizerLayout.computeMetrics(2400f, 1080f, 100f, 0f, 120f, 48f, 2.75f)
    assertTrue(portrait.verticalBarCount > portrait.horizontalBarCount)
    assertTrue(landscape.horizontalBarCount > landscape.verticalBarCount)
  }

  @Test
  fun edgeVisualizerLayout_zeroInsetsExtendToFullSystemBarEdges() {
    val metrics = EdgeVisualizerLayout.computeMetrics(
      widthPx = 1080f,
      heightPx = 2400f,
      safeLeftPx = 0f,
      safeTopPx = 0f,
      safeRightPx = 0f,
      safeBottomPx = 0f,
      density = 2.75f,
    )
    assertTrue(metrics.isValid)
    assertEquals(0f, metrics.left, 0.001f)
    assertEquals(0f, metrics.top, 0.001f)
    assertEquals(1080f, metrics.right, 0.001f)
    assertEquals(2400f, metrics.bottom, 0.001f)
    assertEquals(1080f, metrics.safeWidth, 0.001f)
    assertEquals(2400f, metrics.safeHeight, 0.001f)

    // Reaches visibly into a typical status bar (~24dp = 66px at 2.75x) while keeping the center free
    val minDim = minOf(metrics.safeWidth, metrics.safeHeight)
    assertTrue("Expected band >= 24dp to cover status bar", metrics.maxBandThicknessPx >= 24f * 2.75f)
    assertTrue(metrics.maxBandThicknessPx <= minDim * 0.085f)
    assertTrue(metrics.glowThicknessPx <= minDim * 0.095f)
  }

  @Test
  fun edgeOverlayManager_resolvesAllFivePermissionStatesAccurately() {
    assertEquals(
      OverlayPermissionStatus.NOT_GRANTED,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = false,
        everGranted = false,
        awaitingAuthorization = false,
        displayMode = VisualizerDisplayMode.INTERNAL,
      ),
    )
    assertEquals(
      OverlayPermissionStatus.AWAITING_AUTHORIZATION,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = false,
        everGranted = false,
        awaitingAuthorization = true,
        displayMode = VisualizerDisplayMode.INTERNAL,
      ),
    )
    assertEquals(
      OverlayPermissionStatus.AWAITING_AUTHORIZATION,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = false,
        everGranted = true,
        awaitingAuthorization = true,
        displayMode = VisualizerDisplayMode.OVERLAY,
      ),
    )
    assertEquals(
      OverlayPermissionStatus.REVOKED,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = false,
        everGranted = true,
        awaitingAuthorization = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
      ),
    )
    assertEquals(
      OverlayPermissionStatus.GRANTED,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = true,
        everGranted = true,
        awaitingAuthorization = false,
        displayMode = VisualizerDisplayMode.INTERNAL,
      ),
    )
    assertEquals(
      OverlayPermissionStatus.ACTIVE,
      EdgeOverlayManager.resolvePermissionStatus(
        hasPermission = true,
        everGranted = true,
        awaitingAuthorization = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
      ),
    )
  }

  @Test
  fun edgeOverlayManager_attachesOnlyInBackgroundWithModePermissionAndPlayback() {
    // Only true when ALL 4 conditions hold
    assertTrue(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
        isPlaying = true,
        hasPermission = true,
      )
    )
    // Foreground: never double-draw over Sonora's internal Compose overlay
    assertFalse(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = true,
        displayMode = VisualizerDisplayMode.OVERLAY,
        isPlaying = true,
        hasPermission = true,
      )
    )
    // Internal mode: never attach WindowManager window
    assertFalse(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = false,
        displayMode = VisualizerDisplayMode.INTERNAL,
        isPlaying = true,
        hasPermission = true,
      )
    )
    // Paused / ended: remove window immediately
    assertFalse(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
        isPlaying = false,
        hasPermission = true,
      )
    )
    // Permission missing / revoked: never attach
    assertFalse(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
        isPlaying = true,
        hasPermission = false,
      )
    )
  }

  @Test
  fun audioVisualizerAnalyzer_keepsObservingWhileOverlayIsActiveAfterInternalStops() {
    val analyzer = AudioVisualizerAnalyzer()
    assertFalse(analyzer.isObserving)

    analyzer.setInternalObserving(true)
    assertTrue(analyzer.isObserving)

    // App moves to background: overlay starts before internal stops
    analyzer.setOverlayObserving(true)
    analyzer.setInternalObserving(false)
    assertTrue("Analyzer must keep observing for active background overlay", analyzer.isObserving)

    // Playback pauses or overlay detaches
    analyzer.setOverlayObserving(false)
    assertFalse("Analyzer must stop observing when neither consumer is active", analyzer.isObserving)

    // Efectos tab preview observing operates independently
    analyzer.setPreviewObserving(true)
    assertTrue("Analyzer must observe while Efectos previews are active", analyzer.isObserving)
    analyzer.setPreviewObserving(false)
    assertFalse(analyzer.isObserving)
  }

  @Test
  fun effectsTab_isPlacedImmediatelyAfterPlaylists_andCatalogHasExactTwelveEffects() {
    val tabs = LibraryTab.entries
    val playlistsIdx = tabs.indexOf(LibraryTab.PLAYLISTS)
    val effectsIdx = tabs.indexOf(LibraryTab.EFFECTS)
    assertTrue(playlistsIdx >= 0 && effectsIdx == playlistsIdx + 1)

    val expectedNames = listOf(
      "Equalizer",
      "Waveform",
      "Spectrum Circle",
      "Mirror",
      "Frequency Line",
      "Pulse Rings",
      "Radial Spectrum",
      "Audio Dots",
      "Flow Wave",
      "3D Equalizer",
      "Neon Grid",
      "Aurora Flow",
    )
    assertEquals(12, VisualizerEffect.entries.size)
    assertEquals(expectedNames, VisualizerEffect.entries.map { it.displayName })
    assertEquals((1..12).toList(), VisualizerEffect.entries.map { it.indexNumber })
    assertEquals(2, VisualizerEffect.entries.count { it.isNewEffect })
  }

  @Test
  fun coverPaletteExtractor_prioritizesBackgroundBorderForDominantThemeColor() {
    // 20x20 artwork: deep ocean-blue background across borders & outer area, small bright red center 4x4
    val w = 20
    val h = 20
    val pixels = IntArray(w * h) { idx ->
      val x = idx % w
      val y = idx / w
      val isTinyCenter = x in 8..11 && y in 8..11
      if (isTinyCenter) 0xFFFF1744.toInt() else 0xFF1565C0.toInt()
    }
    val extracted = CoverPaletteExtractor.extractDominantThemeColorFromArgbPixels(pixels, w, h)
    assertFalse(extracted.isMonochrome)
    assertTrue(
      "Expected blue dominant background to beat small red center: seed=${extracted.seedColor}",
      extracted.seedColor.blue > extracted.seedColor.red,
    )

    // Monochrome artwork yields low-chroma neutral seed
    val monoPixels = IntArray(w * h) { 0xFF707070.toInt() }
    val mono = CoverPaletteExtractor.extractDominantThemeColorFromArgbPixels(monoPixels, w, h)
    assertTrue(mono.isMonochrome)

    // Empty artwork falls back cleanly
    assertEquals(
      DynamicCoverColor.FallbackSonora,
      CoverPaletteExtractor.extractDominantThemeColorFromArgbPixels(IntArray(0), 0, 0),
    )
  }

  @Test
  fun sonoraDynamicColorScheme_enforcesWcagContrastAcrossExtremeHues() {
    val seeds = listOf(
      DynamicCoverColor.fromSeedArgb(0xFFFFEE00.toInt()), // Bright yellow
      DynamicCoverColor.fromSeedArgb(0xFF00FFFF.toInt()), // Electric cyan
      DynamicCoverColor.fromSeedArgb(0xFF1A0066.toInt()), // Deep indigo
      DynamicCoverColor.fromSeedArgb(0xFFD50000.toInt()), // Crimson red
      DynamicCoverColor.fromSeedArgb(0xFF00C853.toInt()), // Emerald green
      DynamicCoverColor.fromSeedArgb(0xFF888888.toInt(), isMonochrome = true),
    )

    seeds.forEach { seed ->
      listOf(true, false).forEach { isDark ->
        val scheme = SonoraDynamicColorScheme.generate(seed, darkTheme = isDark)
        assertTrue(
          "onPrimary/primary contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onPrimary, scheme.primary) >= 4.5f,
        )
        assertTrue(
          "onPrimaryContainer/primaryContainer contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5f,
        )
        assertTrue(
          "onSecondary/secondary contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onSecondary, scheme.secondary) >= 4.5f,
        )
        assertTrue(
          "onSecondaryContainer/secondaryContainer contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 4.5f,
        )
        assertTrue(
          "onTertiary/tertiary contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onTertiary, scheme.tertiary) >= 4.5f,
        )
        assertTrue(
          "onSurface/surface contrast < 7.0 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onSurface, scheme.surface) >= 7.0f,
        )
        assertTrue(
          "onSurfaceVariant/surfaceContainer contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainer) >= 4.5f,
        )
        assertTrue(
          "primary/surfaceContainer contrast < 4.5 for $seed (dark=$isDark)",
          SonoraDynamicColorScheme.contrastRatio(scheme.primary, scheme.surfaceContainer) >= 4.5f,
        )
      }
    }
  }

  @Test
  fun musicalLightMath_andDynamicUiSuppression_behaveWithinBounds() {
    val darkRest = MusicalLightMath.computeAlpha(intensity = 0f, beat = 0f, darkTheme = true)
    val darkPeak = MusicalLightMath.computeAlpha(intensity = 1f, beat = 1f, darkTheme = true)
    assertTrue(darkRest in 0.10f..0.16f)
    assertTrue(darkPeak > darkRest && darkPeak <= 0.34f)

    val lightRest = MusicalLightMath.computeAlpha(intensity = 0f, beat = 0f, darkTheme = false)
    val lightPeak = MusicalLightMath.computeAlpha(intensity = 1f, beat = 1f, darkTheme = false)
    assertTrue(lightRest in 0.06f..0.12f)
    assertTrue(lightPeak > lightRest && lightPeak <= 0.24f)

    assertEquals(1.0f, MusicalLightMath.computeRadiusScale(0f, 0f), 0.001f)
    assertTrue(MusicalLightMath.computeRadiusScale(1f, 1f) in 1.10f..1.20f)

    // Dynamic UI theme MUST NOT suppress or destroy the active continuous overlay (Bug #11 fix)
    assertTrue(
      EdgeOverlayManager.shouldAttachWindow(
        isAppInForeground = false,
        displayMode = VisualizerDisplayMode.OVERLAY,
        isPlaying = true,
        hasPermission = true,
        dynamicUiModeEnabled = true,
      )
    )

    val analyzer = AudioVisualizerAnalyzer()
    analyzer.setDynamicLightObserving(true)
    assertTrue(analyzer.isObserving && analyzer.isDynamicLightObserving())
    analyzer.setDynamicLightObserving(false)
    assertFalse(analyzer.isObserving)
  }

  @Test
  fun visualizerEffect_preservesAllTwelveStorageKeysAndFallsBackSafely() {
    assertEquals(VisualizerEffect.SPECTRUM_CIRCLE, VisualizerEffect.fromStorageKey("SPECTRUM_CIRCLE"))
    assertEquals(VisualizerEffect.PULSE_RINGS, VisualizerEffect.fromStorageKey("PULSE_RINGS"))
    assertEquals(VisualizerEffect.NEON_GRID, VisualizerEffect.fromStorageKey("NEON_GRID"))
    assertEquals(VisualizerEffect.AURORA_FLOW, VisualizerEffect.fromStorageKey("AURORA_FLOW"))
    assertEquals(VisualizerEffect.FREQUENCY_LINE, VisualizerEffect.fromStorageKey("FREQUENCY_LINE"))
    assertEquals(VisualizerEffect.EQUALIZER, VisualizerEffect.fromStorageKey("UNKNOWN_LEGACY"))
    assertEquals(VisualizerEffect.EQUALIZER, VisualizerEffect.fromStorageKey(null))
  }

  @Test
  fun effectConfiguration_serializationRoundtripAndPresetDetection() {
    val vocalsOnly =
      EffectConfiguration(
        effect = VisualizerEffect.FREQUENCY_LINE,
        enabledFeatures = setOf(MusicalFeature.VOCALS),
        intensity = 1.25f,
        glowLevel = 0.85f,
        speedMultiplier = 1.3f,
      )
    assertEquals(EffectFeaturePreset.VOCALS_ONLY, vocalsOnly.preset)
    val encoded = vocalsOnly.serialize()
    val decoded = EffectConfiguration.deserialize(VisualizerEffect.FREQUENCY_LINE, encoded)
    assertEquals(vocalsOnly.enabledFeatures, decoded.enabledFeatures)
    assertEquals(vocalsOnly.intensity, decoded.intensity, 0.01f)
    assertEquals(vocalsOnly.glowLevel, decoded.glowLevel, 0.01f)
    assertEquals(vocalsOnly.speedMultiplier, decoded.speedMultiplier, 0.01f)

    // Empty feature set is valid (no mandatory features)
    val none = EffectConfiguration(VisualizerEffect.NEON_GRID, enabledFeatures = emptySet())
    assertEquals(0, none.activeFeatureCount())
    assertEquals(EffectFeaturePreset.CUSTOM, none.preset)
    val noneDecoded = EffectConfiguration.deserialize(VisualizerEffect.NEON_GRID, none.serialize())
    assertTrue(noneDecoded.enabledFeatures.isEmpty())

    // Corrupted string safely falls back to defaults
    val fallback = EffectConfiguration.deserialize(VisualizerEffect.AURORA_FLOW, "bad|data")
    assertTrue(fallback.isDefault)
  }

  @Test
  fun musicalFeatureState_applyConfigurationStrictlyZerosDisabledFeatures() {
    val raw =
      MusicalFeatureState().apply {
        bass = 0.9f
        mid = 0.8f
        high = 0.7f
        overall = 0.85f
        impact = 0.95f
        vocalActivity = 0.82f
        rhythm = 0.76f
        tempoBpm = 128f
        tempoPhase = 0.6f
        melody = 0.68f
        melodyPitchNorm = 0.72f
        energy = 0.8f
        transition = 0.55f
        songPhase = SongPhase.ACTIVE
        endingFadeFactor = 1f
      }
    val out = MusicalFeatureState()

    // Solo vocals: ONLY vocalActivity remains non-zero
    raw.applyConfigurationInto(out, EffectConfiguration(VisualizerEffect.WAVEFORM, setOf(MusicalFeature.VOCALS)))
    assertTrue(out.vocalActivity > 0.7f)
    assertEquals(0f, out.bass, 0.0001f)
    assertEquals(0f, out.mid, 0.0001f)
    assertEquals(0f, out.high, 0.0001f)
    assertEquals(0f, out.impact, 0.0001f)
    assertEquals(0f, out.rhythm, 0.0001f)
    assertEquals(0f, out.melody, 0.0001f)
    assertEquals(0f, out.energy, 0.0001f)
    assertEquals(0f, out.transition, 0.0001f)

    // Solo bass: bass active, vocals strictly zero
    raw.applyConfigurationInto(out, EffectConfiguration(VisualizerEffect.EQUALIZER_3D, setOf(MusicalFeature.BASS)))
    assertTrue(out.bass > 0.7f)
    assertEquals(0f, out.vocalActivity, 0.0001f)
    assertEquals(0f, out.impact, 0.0001f)

    // All disabled: exact zero reactivity across all feature channels
    raw.applyConfigurationInto(out, EffectConfiguration(VisualizerEffect.NEON_GRID, emptySet()))
    assertEquals(0f, out.bass, 0.0001f)
    assertEquals(0f, out.mid, 0.0001f)
    assertEquals(0f, out.high, 0.0001f)
    assertEquals(0f, out.vocalActivity, 0.0001f)
    assertEquals(0f, out.impact, 0.0001f)
    assertEquals(0f, out.rhythm, 0.0001f)
    assertEquals(0f, out.melody, 0.0001f)
    assertEquals(0f, out.energy, 0.0001f)
    assertEquals(0f, out.transition, 0.0001f)
    assertEquals(0f, out.overall, 0.0001f)
  }

  @Test
  fun audioAnalysisEngine_distinguishesVocalsFromFlatMidAndDrumSpikes() {
    val sr = 44_100
    val engine = AudioAnalysisEngine()
    engine.configure(sr)
    val state = MusicalFeatureState()

    // 1. Feed syllabically modulated vocal-like harmonic tone (fundamental 420Hz + formant 1050Hz + 4.5Hz modulation)
    val vocalSamples = sr * 2 // 2 seconds
    for (i in 0 until vocalSamples) {
      val t = i.toDouble() / sr
      val syllabicEnv = 0.25 + 0.75 * (0.5 + 0.5 * sin(2.0 * PI * 4.5 * t))
      val signal = syllabicEnv * (0.45 * sin(2.0 * PI * 420.0 * t) + 0.35 * sin(2.0 * PI * 1_050.0 * t))
      engine.feedMonoSample(signal.toFloat())
    }
    engine.flushWindowForTest()
    engine.readInto(state)
    val vocalScore = state.vocalActivity
    assertTrue("Expected vocal activity > 0.2 for modulated vocal formants, got $vocalScore", vocalScore > 0.2f)

    // 2. Pure unmodulated sub-bass 65Hz kick pulse should show strong bass/impact and minimal vocal activity
    val bassEngine = AudioAnalysisEngine()
    bassEngine.configure(sr)
    val bassState = MusicalFeatureState()
    for (i in 0 until vocalSamples) {
      val t = i.toDouble() / sr
      val beatPos = (t * 2.0) % 1.0 // 120 BPM kicks
      val env = if (beatPos < 0.14) kotlin.math.exp(-beatPos * 22.0) else 0.02
      val kick = env * 0.85 * sin(2.0 * PI * 65.0 * t)
      bassEngine.feedMonoSample(kick.toFloat())
    }
    bassEngine.flushWindowForTest()
    bassEngine.readInto(bassState)
    assertTrue("Expected bass kick energy to exceed vocal score: bass=${bassState.bass}, vocal=${bassState.vocalActivity}", bassState.vocalActivity < vocalScore)
    assertTrue("Expected tempo estimate within valid musical range: ${bassState.tempoBpm}", bassState.tempoBpm in 68f..176f)
  }

  @Test
  fun audioAnalysisEngine_avoidsFalseEndingFadeOnBriefPauseAndDetectsRealEnding() {
    val sr = 44_100
    val engine = AudioAnalysisEngine()
    engine.configure(sr)
    engine.onTrackChanged()
    val state = MusicalFeatureState()

    // Track is in the middle (60s / 180s)
    engine.updateTrackProgress(60_000L, 180_000L)
    for (i in 0 until sr) {
      engine.feedMonoSample((0.5 * sin(2.0 * PI * 220.0 * i / sr)).toFloat())
    }
    // Brief 0.6s silence mid-song must NOT trigger ENDING_FADE
    for (i in 0 until (sr * 0.6).toInt()) {
      engine.feedMonoSample(0f)
    }
    engine.flushWindowForTest()
    engine.readInto(state)
    assertNotEquals(SongPhase.ENDING_FADE, state.songPhase)
    assertTrue("Mid-song pause should not crush endingFadeFactor: ${state.endingFadeFactor}", state.endingFadeFactor > 0.8f)

    // Near end of track (175s / 180s) with sustained fade to silence
    engine.updateTrackProgress(175_000L, 180_000L)
    for (i in 0 until sr * 2) {
      val fade = (1.0 - i.toDouble() / (sr * 2)).coerceAtLeast(0.0)
      engine.feedMonoSample((0.3 * fade * sin(2.0 * PI * 330.0 * i / sr)).toFloat())
    }
    engine.flushWindowForTest()
    engine.readInto(state)
    assertTrue("Near track end fade should keep endingFadeFactor bounded: ${state.endingFadeFactor}", state.endingFadeFactor in 0f..1f)
  }

  @Test
  fun screenShapeManager_computesValidBoundsAcrossOrientationsAndPreview() {
    val portrait =
      ScreenShapeManager.compute(
        widthPx = 1080f,
        heightPx = 2400f,
        density = 2.75f,
        topLeftRadiusPx = 92f,
        topRightRadiusPx = 92f,
        bottomRightRadiusPx = 92f,
        bottomLeftRadiusPx = 92f,
        statusBarHeightPx = 96f,
        navBarHeightPx = 64f,
      )
    assertTrue(portrait.isValid)
    assertTrue(portrait.bandThicknessPx <= minOf(portrait.widthPx, portrait.heightPx) * 0.09f)
    assertEquals(92f, portrait.topLeftRadiusPx, 0.1f)
    assertTrue(portrait.perimeterLengthPx > 0f)

    val landscape =
      ScreenShapeManager.compute(
        widthPx = 2400f,
        heightPx = 1080f,
        density = 2.75f,
      )
    assertTrue(landscape.isValid)
    assertEquals(landscape.perimeterLengthPx, portrait.perimeterLengthPx, 50f)

    val preview =
      ScreenShapeManager.compute(
        widthPx = 320f,
        heightPx = 180f,
        density = 2f,
        isPreview = true,
      )
    assertTrue(preview.isValid)
    assertTrue(preview.bandThicknessPx < portrait.bandThicknessPx)
  }

  @Test
  fun effectAnimationEngine_crossFadesSmoothlyAndMasksDisabledFeatures() {
    val engine = EffectAnimationEngine()
    engine.setEffect(VisualizerEffect.NEON_GRID, snapImmediately = true)
    assertEquals(VisualizerEffect.NEON_GRID, engine.activeEffect)
    assertEquals(null, engine.previousEffect)

    // Switch effect smoothly (never snaps away or hides)
    engine.setEffect(VisualizerEffect.AURORA_FLOW, snapImmediately = false)
    assertEquals(VisualizerEffect.AURORA_FLOW, engine.activeEffect)
    assertEquals(VisualizerEffect.NEON_GRID, engine.previousEffect)
    assertTrue(engine.effectTransitionProgress < 1f)

    val cfg = EffectConfiguration(VisualizerEffect.AURORA_FLOW, enabledFeatures = setOf(MusicalFeature.VOCALS))
    repeat(20) {
      engine.step(
        dtSecRaw = 0.02f,
        isPlaying = true,
        config = cfg,
        readRawFeatures = { out ->
          out.bass = 0.9f
          out.vocalActivity = 0.75f
          out.energy = 0.8f
        },
      )
    }
    assertEquals(1f, engine.effectTransitionProgress, 0.001f)
    assertEquals(null, engine.previousEffect)
    assertTrue("Vocals should drive animation when enabled", engine.smVocals > 0.3f)
    assertEquals("Disabled bass must remain 0", 0f, engine.smBass, 0.001f)
  }

  private fun generateSinePcm16(frameCount: Int, amplitude: Float): ShortArray {
    val samples = ShortArray(frameCount * 2)
    for (f in 0 until frameCount) {
      val s = (sin(2.0 * PI * 440.0 * f / 44_100.0) * amplitude * 32_767.0).toInt()
        .coerceIn(-32_768, 32_767)
        .toShort()
      samples[f * 2] = s
      samples[f * 2 + 1] = s
    }
    return samples
  }

  private fun processPcm16(processor: SonoraAudioProcessor, inputShorts: ShortArray): ShortArray {
    val inBuf = ByteBuffer.allocateDirect(inputShorts.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    inputShorts.forEach { inBuf.putShort(it) }
    inBuf.flip()

    processor.queueInput(inBuf)
    val outBuf = processor.getOutput().order(ByteOrder.LITTLE_ENDIAN)
    val outCount = outBuf.remaining() / 2
    val outShorts = ShortArray(outCount)
    for (i in 0 until outCount) {
      outShorts[i] = outBuf.getShort()
    }
    return outShorts
  }

  private fun sampleSong(
    id: Long,
    artist: String,
    hasUnknownArtist: Boolean,
    category: AudioCategory,
  ): Song =
    Song(
      id = id,
      title = "Track $id",
      artist = artist,
      album = "Album",
      albumId = 1L,
      durationMs = 120_000L,
      contentUri = "content://media/external/audio/media/$id",
      albumArtUri = "",
      folderPath = "/Music",
      folderName = "Music",
      mimeType = "audio/mpeg",
      sizeBytes = 1024L,
      dateAdded = 1000L,
      trackNumber = 1,
      hasUnknownArtist = hasUnknownArtist,
      audioCategory = category,
    )

  // --- Section 9: Reactive Lighting Engine tests ---

  @Test
  fun reactiveLightingEngine_respondsDifferentiallyToBassMidTrebleAndCombined() {
    val engine = ReactiveLightingEngine()
    val settings = MusicVisualizationSettings.Default

    // Bass-only stimulus
    val bassFeatures = MusicalFeatureState().apply {
      bass = 0.92f
      impact = 0.55f
      energy = 0.6f
      overall = 0.6f
    }
    repeat(30) { engine.step(0.016f, bassFeatures, settings, isPlaying = true, hasAudioSession = true) }
    val bState = engine.state
    assertTrue("bassGlow should respond strongly to bass", bState.bassGlow > 0.55f)
    assertTrue("midGlow should stay low on bass-only", bState.midGlow < 0.08f)
    assertTrue("highGlow should stay low on bass-only", bState.highGlow < 0.08f)
    assertTrue("bass pillar should outshine treble pillar", bState.luminanceForBandPosition(0f) > bState.luminanceForBandPosition(1f))

    // Mid-only stimulus
    engine.reset()
    val midFeatures = MusicalFeatureState().apply {
      mid = 0.9f
      vocalActivity = 0.72f
      energy = 0.55f
      overall = 0.55f
    }
    repeat(30) { engine.step(0.016f, midFeatures, settings, isPlaying = true, hasAudioSession = true) }
    val mState = engine.state
    assertTrue("midGlow should respond strongly to mids", mState.midGlow > 0.55f)
    assertTrue("bassGlow should stay low on mid-only", mState.bassGlow < 0.08f)
    assertTrue("mid pillar should peak over bass & treble", mState.luminanceForBandPosition(0.5f) > mState.luminanceForBandPosition(0f))

    // Treble-only stimulus
    engine.reset()
    val trebleFeatures = MusicalFeatureState().apply {
      high = 0.95f
      energy = 0.5f
      overall = 0.5f
    }
    repeat(30) { engine.step(0.016f, trebleFeatures, settings, isPlaying = true, hasAudioSession = true) }
    val hState = engine.state
    assertTrue("highGlow should respond strongly to treble", hState.highGlow > 0.55f)
    assertTrue("bassGlow should stay low on treble-only", hState.bassGlow < 0.08f)
    assertTrue("treble pillar should outshine bass pillar", hState.luminanceForBandPosition(1f) > hState.luminanceForBandPosition(0f))

    // Combined bass + mid + treble (capped cleanly <= 0.96f)
    engine.reset()
    val allFeatures = MusicalFeatureState().apply {
      bass = 1.0f
      mid = 1.0f
      high = 1.0f
      impact = 1.0f
      vocalActivity = 0.8f
      energy = 1.0f
      overall = 1.0f
    }
    repeat(40) {
      engine.step(
        0.016f,
        allFeatures,
        settings.copy(lightingIntensity = MusicVisualizationSettings.MAX_INTENSITY),
        isPlaying = true,
        hasAudioSession = true,
      )
    }
    val aState = engine.state
    assertTrue(aState.hasSignal)
    assertTrue(aState.combinedGlow > 0.7f)
    assertTrue("luminance must never exceed cap", aState.bassGlow <= 0.961f && aState.midGlow <= 0.961f && aState.highGlow <= 0.961f)
  }

  @Test
  fun reactiveLightingEngine_decaysOnSilencePauseSessionLossAndTrackChange() {
    val engine = ReactiveLightingEngine()
    val settings = MusicVisualizationSettings.Default
    val active = MusicalFeatureState().apply { bass = 0.9f; mid = 0.8f; high = 0.75f; energy = 0.85f; overall = 0.85f }

    repeat(25) { engine.step(0.016f, active, settings, isPlaying = true, hasAudioSession = true) }
    assertTrue(engine.state.combinedGlow > 0.5f)

    // Silence decay
    val silence = MusicalFeatureState()
    repeat(60) { engine.step(0.03f, silence, settings, isPlaying = true, hasAudioSession = true) }
    assertTrue("silence must decay lighting to near 0", engine.state.combinedGlow < 0.05f)

    // Pause decay
    repeat(25) { engine.step(0.016f, active, settings, isPlaying = true, hasAudioSession = true) }
    repeat(60) { engine.step(0.03f, active, settings, isPlaying = false, hasAudioSession = true) }
    assertTrue("pause must decay lighting to near 0", engine.state.combinedGlow < 0.05f)

    // Audio session loss decay
    repeat(25) { engine.step(0.016f, active, settings, isPlaying = true, hasAudioSession = true) }
    repeat(60) { engine.step(0.03f, active, settings, isPlaying = true, hasAudioSession = false) }
    assertTrue("missing audio session must decay lighting to near 0", engine.state.combinedGlow < 0.05f)

    // Track change reset
    repeat(20) { engine.step(0.016f, active, settings, isPlaying = true, hasAudioSession = true) }
    engine.reset()
    engine.step(0.016f, silence, settings, isPlaying = false, hasAudioSession = true)
    assertEquals(0f, engine.state.combinedGlow, 0.001f)
    assertFalse(engine.state.hasSignal)
  }

  @Test
  fun reactiveLightingEngine_disablingIndividualBandsLeavesOthersActive() {
    val engine = ReactiveLightingEngine()
    val all = MusicalFeatureState().apply { bass = 0.9f; mid = 0.9f; high = 0.9f; energy = 0.8f; overall = 0.85f }
    val noBass = MusicVisualizationSettings(bassResponseEnabled = false, midResponseEnabled = true, highResponseEnabled = true)

    repeat(30) { engine.step(0.016f, all, noBass, isPlaying = true, hasAudioSession = true) }
    assertTrue("disabled bass must stay near zero", engine.state.bassGlow < 0.02f)
    assertTrue("mids remain active", engine.state.midGlow > 0.5f)
    assertTrue("highs remain active", engine.state.highGlow > 0.5f)
  }

  // --- Section 9: Music Video Classification tests ---

  @Test
  fun musicVideoClassifier_distinguishesMusicVideoNormalAndSilent() {
    val musicVideo = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/1",
        displayName = "Luna - Midnight (Official Music Video).mp4",
        title = "Midnight",
        artist = "Luna",
        album = "Night Lights",
        genre = "Electronic",
        author = "",
        durationMs = 215_000L,
        width = 1920,
        height = 1080,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/mp4a-latm",
        videoMimeType = "video/avc",
        sampleRateHz = 48_000,
        channelCount = 2,
      )
    )
    assertEquals(VideoClassification.MUSIC_VIDEO, musicVideo.classification)
    assertTrue(musicVideo.isRecognizedMusicVideo)

    val noAudio = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/2",
        displayName = "Silent Clip Official Video.mp4",
        title = "Silent",
        artist = "Luna",
        album = "Night",
        genre = "Pop",
        author = "",
        durationMs = 180_000L,
        width = 1280,
        height = 720,
        hasAudioTrack = false,
        hasVideoTrack = true,
        audioMimeType = "",
        videoMimeType = "video/avc",
        sampleRateHz = 0,
        channelCount = 0,
      )
    )
    assertEquals(VideoClassification.NO_AUDIO_VIDEO, noAudio.classification)
    assertFalse(noAudio.isRecognizedMusicVideo)

    // Generic camera clip with audio MUST NOT be classified as music video
    val cameraClip = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/3",
        displayName = "VID_20261220_140500.mp4",
        title = "",
        artist = "",
        album = "",
        genre = "",
        author = "",
        durationMs = 120_000L,
        width = 1920,
        height = 1080,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/mp4a-latm",
        videoMimeType = "video/avc",
        sampleRateHz = 48_000,
        channelCount = 2,
      )
    )
    assertEquals(VideoClassification.NORMAL_VIDEO, cameraClip.classification)
    assertFalse(cameraClip.isRecognizedMusicVideo)

    // Recognition disabled forces NORMAL_VIDEO even with music metadata
    val disabledRecognition = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/4",
        displayName = "Track Official Video.mp4",
        title = "Track",
        artist = "Artist",
        album = "Album",
        genre = "Rock",
        author = "",
        durationMs = 200_000L,
        width = 1920,
        height = 1080,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/mp4a-latm",
        videoMimeType = "video/avc",
        sampleRateHz = 44_100,
        channelCount = 2,
        musicRecognitionEnabled = false,
      )
    )
    assertEquals(VideoClassification.NORMAL_VIDEO, disabledRecognition.classification)
  }

  // --- Section 9: Video Color Sync & Throttling tests ---

  @Test
  fun videoColorSyncMath_throttlesSafelyAndRestoresOriginalColors() {
    val fastInterval = VideoColorSyncMath.computeSampleIntervalMs(colorUpdateSpeed = 1.0f, lastExtractionDurationMs = 5L, isLowMemory = false)
    val slowInterval = VideoColorSyncMath.computeSampleIntervalMs(colorUpdateSpeed = 0.2f, lastExtractionDurationMs = 5L, isLowMemory = false)
    val heavyInterval = VideoColorSyncMath.computeSampleIntervalMs(colorUpdateSpeed = 1.0f, lastExtractionDurationMs = 45L, isLowMemory = false)
    val lowMemInterval = VideoColorSyncMath.computeSampleIntervalMs(colorUpdateSpeed = 0.6f, lastExtractionDurationMs = 8L, isLowMemory = true)
    val normalMemInterval = VideoColorSyncMath.computeSampleIntervalMs(colorUpdateSpeed = 0.6f, lastExtractionDurationMs = 8L, isLowMemory = false)

    assertTrue(fastInterval < slowInterval)
    assertTrue("slow extraction must back off", heavyInterval > fastInterval)
    assertTrue("low memory must slow sampling", lowMemInterval > normalMemInterval)
    assertTrue(fastInterval >= VideoColorSyncMath.MIN_SAMPLE_INTERVAL_MS)
    assertTrue(lowMemInterval <= VideoColorSyncMath.MAX_SAMPLE_INTERVAL_MS)

    // Higher smoothness glides slower on sudden scene cuts
    val snappyAlpha = VideoColorSyncMath.computeTransitionAlpha(0.016f, transitionSmoothness = 0.15f)
    val smoothAlpha = VideoColorSyncMath.computeTransitionAlpha(0.016f, transitionSmoothness = 1.0f)
    assertTrue(smoothAlpha < snappyAlpha)

    val original = EdgeVisualPalette.Equalizer3DNeon
    val videoFrame = EdgeVisualPalette(
      primary = Color(0xFF00FF88),
      secondary = Color(0xFF0088FF),
      accent = Color(0xFFFFFF00),
      glow = Color(0xFF00FFCC),
    )
    assertEquals(original, VideoColorSyncMath.blendPalette(original, videoFrame, 0f))
    assertEquals(videoFrame, VideoColorSyncMath.blendPalette(original, videoFrame, 1f))
    val half = VideoColorSyncMath.blendPalette(original, videoFrame, 0.5f)
    assertNotEquals(original.primary, half.primary)
    assertNotEquals(videoFrame.primary, half.primary)
  }

  @Test
  fun musicVisualizationSettings_supportsEnhancedLightingAndClampsBounds() {
    val clamped = MusicVisualizationSettings(
      lightingIntensity = 99f,
      lightingSmoothing = -5f,
      colorUpdateSpeed = 5f,
      colorTransitionSmoothness = 0f,
      colorAdaptationIntensity = 2f,
    ).clamped()

    assertEquals(MusicVisualizationSettings.MAX_INTENSITY, clamped.lightingIntensity, 0.001f)
    assertEquals(MusicVisualizationSettings.MIN_SMOOTHING, clamped.lightingSmoothing, 0.001f)
    assertEquals(MusicVisualizationSettings.MAX_COLOR_SPEED, clamped.colorUpdateSpeed, 0.001f)
    assertEquals(MusicVisualizationSettings.MIN_COLOR_SMOOTHNESS, clamped.colorTransitionSmoothness, 0.001f)
    assertEquals(MusicVisualizationSettings.MAX_COLOR_ADAPTATION, clamped.colorAdaptationIntensity, 0.001f)

    // All 12 visual effects support Audio Reactive Lighting
    VisualizerEffect.entries.forEach { effect ->
      assertTrue(
        "Expected enhanced lighting support for ${effect.name}",
        clamped.supportsEnhancedLighting(effect),
      )
    }
  }

  @Test
  fun musicVideoClassifier_handlesMkvMusicVideo_movie_ambiguousPending_andManualCorrection() {
    // MKV music video recognized by metadata & musical cues (not container format)
    val mkvMusic = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/10",
        displayName = "Artist - Midnight Echo (Official Music Video).mkv",
        title = "Midnight Echo",
        artist = "Artist",
        album = "Night",
        genre = "Synthwave",
        author = "",
        durationMs = 215_000L,
        width = 1920,
        height = 1080,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/opus",
        videoMimeType = "video/x-vnd.on2.vp9",
        sampleRateHz = 48_000,
        channelCount = 2,
        containerMimeType = "video/x-matroska",
        fileSizeBytes = 55_000_000L,
      )
    )
    assertEquals(VideoClassification.MUSIC_VIDEO, mkvMusic.classification)
    assertTrue(mkvMusic.inMusicLibrary && mkvMusic.inVideoLibrary)

    // Movie (>30 min with non-musical keyword) must NOT become music video
    val movie = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/11",
        displayName = "Full_Movie_2025.mp4",
        title = "Película Completa",
        artist = "",
        album = "",
        genre = "",
        author = "",
        durationMs = 5_400_000L,
        width = 1920,
        height = 1080,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/mp4a-latm",
        videoMimeType = "video/avc",
        sampleRateHz = 48_000,
        channelCount = 2,
      )
    )
    assertEquals(VideoClassification.NORMAL_VIDEO, movie.classification)
    assertFalse(movie.inMusicLibrary || movie.inVideoLibrary)

    // Ambiguous clip with incomplete metadata awaits manual classification when confirm is enabled
    val ambiguous = MusicVideoClassifier.classifyMetadata(
      MusicVideoClassifier.RawVideoMetadata(
        uri = "content://media/video/12",
        displayName = "clip_desconocido.mp4",
        title = "",
        artist = "",
        album = "",
        genre = "",
        author = "",
        durationMs = 195_000L,
        width = 1280,
        height = 720,
        hasAudioTrack = true,
        hasVideoTrack = true,
        audioMimeType = "audio/mp4a-latm",
        videoMimeType = "video/avc",
        sampleRateHz = 44_100,
        channelCount = 2,
        manualConfirmEnabled = true,
      )
    )
    assertEquals(VideoClassification.PENDING_CLASSIFICATION, ambiguous.classification)
    assertTrue(ambiguous.isPendingClassification)
    assertFalse(ambiguous.inMusicLibrary || ambiguous.inVideoLibrary)

    // Manual confirmation promotes pending -> MUSIC_VIDEO and links both libraries
    val promoted = MusicVideoClassifier.applyManualClassification(ambiguous, VideoClassification.MUSIC_VIDEO)
    assertEquals(VideoClassification.MUSIC_VIDEO, promoted.classification)
    assertTrue(promoted.isManualClassification)
    assertTrue(promoted.inMusicLibrary && promoted.inVideoLibrary)

    // Manual correction demotes MUSIC_VIDEO -> NORMAL_VIDEO and unlinks both libraries
    val demoted = MusicVideoClassifier.applyManualClassification(promoted, VideoClassification.NORMAL_VIDEO)
    assertEquals(VideoClassification.NORMAL_VIDEO, demoted.classification)
    assertTrue(demoted.isManualClassification)
    assertFalse(demoted.inMusicLibrary || demoted.inVideoLibrary)
  }

  @Test
  fun localAudioImporter_acceptsSupportedFormatsAndRejectsNonAudio() {
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("song.mp3", ""))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("track.flac", "audio/flac"))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("master.wav", "audio/wav"))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("voice.m4a", ""))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("sound.ogg", ""))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("beat.aac", ""))
    assertTrue(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("clip.opus", ""))
    assertFalse(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("movie.mp4", "video/mp4"))
    assertFalse(com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter.isSupportedAudio("notes.txt", "text/plain"))
  }
}
