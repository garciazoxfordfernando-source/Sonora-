package com.sonora.musiclocal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.EffectConfigSheetContent
import com.sonora.musiclocal.ui.components.EffectRenderState
import com.sonora.musiclocal.ui.components.EffectRenderer
import com.sonora.musiclocal.ui.theme.SonoraTheme
import com.sonora.musiclocal.ui.util.CoverPaletteExtractor
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.ScreenShapeGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicalRainbowAndOceanWaveTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val musicFeed: (MusicalFeatureState) -> Unit = { out ->
    out.bass = 0.85f
    out.mid = 0.60f
    out.high = 0.72f
    out.impact = 0.78f
    out.vocalActivity = 0.50f
    out.rhythm = 0.82f
    out.tempoBpm = 124f
    out.melody = 0.68f
    out.melodyPitchNorm = 0.62f
    out.energy = 0.80f
    out.transition = 0.45f
    out.overall = 0.76f
    out.endingFadeFactor = 1f
    for (i in out.bands.indices) out.bands[i] = 0.42f + (i % 4) * 0.14f
    for (i in out.segments.indices) out.segments[i] = 0.52f
  }

  private fun testGeometry() = ScreenShapeGeometry(
    widthPx = 240f,
    heightPx = 480f,
    insetLeftPx = 0f,
    insetTopPx = 0f,
    insetRightPx = 0f,
    insetBottomPx = 0f,
    topLeftRadiusPx = 16f,
    topRightRadiusPx = 16f,
    bottomRightRadiusPx = 16f,
    bottomLeftRadiusPx = 16f,
    statusBarHeightPx = 24f,
    navBarHeightPx = 24f,
    bandThicknessPx = 16f,
    glowThicknessPx = 28f,
    lineStrokePx = 3f,
    perimeterLengthPx = 1440f,
    density = 2f,
  )

  @Test
  fun `defaults are Normal animation mode and Original color mode with v3 round trip`() {
    val defaultCfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D)
    assertEquals(Equalizer3DAnimationMode.NORMAL, defaultCfg.equalizer3DAnimationMode)
    assertEquals(VisualizerColorMode.ORIGINAL, defaultCfg.colorMode)
    assertTrue(defaultCfg.isDefault)

    val custom = defaultCfg.copy(
      colorMode = VisualizerColorMode.MUSICAL_RAINBOW,
      equalizer3DAnimationMode = Equalizer3DAnimationMode.OCEAN_WAVE,
      enabledFeatures = setOf(MusicalFeature.BASS, MusicalFeature.MELODY),
    )
    val encoded = custom.serialize()
    assertTrue(encoded.startsWith("v3|"))
    val decoded = EffectConfiguration.deserialize(VisualizerEffect.EQUALIZER_3D, encoded)
    assertEquals(VisualizerColorMode.MUSICAL_RAINBOW, decoded.colorMode)
    assertEquals(Equalizer3DAnimationMode.OCEAN_WAVE, decoded.equalizer3DAnimationMode)
    assertEquals(custom.enabledFeatures, decoded.enabledFeatures)
    assertEquals(12, VisualizerEffect.entries.size)
  }

  @Test
  fun `musical rainbow derives colors strictly from visual source without inventing foreign hues`() {
    // 1) Warm red/orange artwork -> strictly warm gamut (never injects blue/violet)
    val warmPixels = IntArray(400) { idx ->
      if (idx % 2 == 0) Color.rgb(220, 48, 32) else Color.rgb(245, 130, 30)
    }
    val warmPalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(warmPixels)
    assertTrue(warmPalette.hasRealSource)
    val warmSwatches = warmPalette.resolvedSwatches().map { android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }.toIntArray()
    assertTrue(warmSwatches.size >= 2)
    for (step in 0..40) {
      val rgb = EffectAnimationEngine.sampleFromPalette(warmSwatches, warmSwatches.size, step / 40f)
      val r = (rgb ushr 16) and 0xFF
      val b = rgb and 0xFF
      assertTrue("Warm cover sample must remain warm (r=$r b=$b)", r > b + 60)
    }

    // 2) Green/teal video frame -> strictly green/teal gamut
    val tealPixels = IntArray(400) { idx ->
      if (idx % 2 == 0) Color.rgb(25, 190, 120) else Color.rgb(20, 165, 185)
    }
    val tealPalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(tealPixels)
    assertTrue(tealPalette.hasRealSource)
    val tealSwatches = tealPalette.resolvedSwatches().map { android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }.toIntArray()
    for (step in 0..40) {
      val rgb = EffectAnimationEngine.sampleFromPalette(tealSwatches, tealSwatches.size, step / 40f)
      val r = (rgb ushr 16) and 0xFF
      val g = (rgb ushr 8) and 0xFF
      assertTrue("Teal scene sample must remain green/teal (r=$r g=$g)", g > r + 50)
    }

    // 3) Monochrome artwork -> strictly neutral grayscale (zero fake slate/blue tint)
    val monoPixels = IntArray(400) { idx ->
      val v = if (idx % 2 == 0) 90 else 190
      Color.rgb(v, v, v)
    }
    val monoPalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(monoPixels)
    assertTrue(monoPalette.hasRealSource)
    for (c in monoPalette.resolvedSwatches()) {
      assertTrue("Monochrome swatch must stay neutral (r=${c.red}, g=${c.green}, b=${c.blue})",
        kotlin.math.abs(c.red - c.green) < 0.02f && kotlin.math.abs(c.green - c.blue) < 0.02f)
    }
  }

  @Test
  fun `musical rainbow evolves strictly with audio and freezes during silence`() {
    val engine = EffectAnimationEngine().apply {
      setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    }
    val sourcePalette = CoverPaletteExtractor.extractPaletteFromArgbPixels(
      IntArray(400) { idx ->
        when (idx % 3) {
          0 -> Color.rgb(225, 40, 45)
          1 -> Color.rgb(245, 165, 25)
          else -> Color.rgb(200, 65, 120)
        }
      }
    )
    engine.setSourcePalette(sourcePalette)
    val rainbowCfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D).copy(
      colorMode = VisualizerColorMode.MUSICAL_RAINBOW,
    )
    val startPos = engine.musicalColorPosition
    val startColor = engine.rainbowPrimaryArgb

    // Active audio advances color position and smoothly blends real source colors
    repeat(30) {
      engine.step(0.016f, isPlaying = true, config = rainbowCfg, readRawFeatures = musicFeed, hasAudioSession = true)
    }
    val activePos = engine.musicalColorPosition
    val activeColor = engine.rainbowPrimaryArgb
    assertTrue(activePos > startPos)
    assertNotEquals(startColor, activeColor)

    // Paused/silent (without preview fallback) freezes color evolution completely
    repeat(30) {
      engine.step(0.016f, isPlaying = false, config = rainbowCfg, readRawFeatures = null, isPreviewFallbackWhenPaused = false, hasAudioSession = false)
    }
    assertEquals(activePos, engine.musicalColorPosition, 0.0001f)
    assertEquals(activeColor, engine.rainbowPrimaryArgb)

    // Changing media source updates palette cleanly without resetting animation phase
    val phaseBeforeSwap = engine.phaseTimeSec
    val greenScene = CoverPaletteExtractor.extractPaletteFromArgbPixels(
      IntArray(400) { idx -> if (idx % 2 == 0) Color.rgb(25, 195, 95) else Color.rgb(18, 150, 175) }
    )
    engine.setSourcePalette(greenScene)
    repeat(60) {
      engine.step(0.016f, isPlaying = true, config = rainbowCfg, readRawFeatures = musicFeed, hasAudioSession = true)
    }
    assertTrue(engine.phaseTimeSec > phaseBeforeSwap)
    val gAfter = (engine.rainbowPrimaryArgb ushr 8) and 0xFF
    val rAfter = (engine.rainbowPrimaryArgb ushr 16) and 0xFF
    assertTrue("Expected smooth transition toward green/teal scene (r=$rAfter g=$gAfter)", gAfter > rAfter)
  }

  @Test
  fun `ocean wave mode propagates continuous audio-driven wave across pillars and fades when silent`() {
    val engine = EffectAnimationEngine().apply {
      setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    }
    val waveCfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D).copy(
      equalizer3DAnimationMode = Equalizer3DAnimationMode.OCEAN_WAVE,
    )

    repeat(50) {
      engine.step(0.016f, isPlaying = true, config = waveCfg, readRawFeatures = musicFeed, hasAudioSession = true)
    }
    assertTrue(engine.oceanWaveBlend > 0.9f)
    assertTrue(engine.oceanWavePhase > 0f)
    assertTrue(engine.oceanWaveCrest > 0.3f)

    // Verify neighboring pillars show distinct smoothly varying heights forming a continuous wave
    val heights = (0 until 16).map { engine.pillarEnergyForMode(it, 16, edgeSeed = 0) }
    assertTrue(heights.all { it.isFinite() && it in 0f..1f })
    assertTrue(heights.max() - heights.min() > 0.04f)
    assertTrue(heights.any { it > 0.3f })

    // Verify wave crest decays cleanly when playback stops
    repeat(60) {
      engine.step(0.016f, isPlaying = false, config = waveCfg, readRawFeatures = null, isPreviewFallbackWhenPaused = false, hasAudioSession = false)
    }
    assertTrue(engine.oceanWaveCrest < 0.15f)
  }

  @Test
  fun `switching color mode does not reset animation and switching animation does not reset color`() {
    val engine = EffectAnimationEngine().apply {
      setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    }
    var cfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D)
    repeat(20) {
      engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = musicFeed, hasAudioSession = true)
    }

    // Switch color mode only -> animation phases remain uninterrupted
    val phaseBeforeColor = engine.phaseTimeSec
    val waveBeforeColor = engine.oceanWavePhase
    val bandBeforeColor = engine.pillarBandPhase
    cfg = cfg.copy(colorMode = VisualizerColorMode.MUSICAL_RAINBOW)
    engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = musicFeed, hasAudioSession = true)
    assertTrue(engine.phaseTimeSec > phaseBeforeColor)
    assertTrue(engine.oceanWavePhase >= waveBeforeColor)
    assertTrue(engine.pillarBandPhase >= bandBeforeColor)

    // Switch animation mode only -> color position & rainbow palette continue smoothly without reset
    val colorPosBeforeAnim = engine.musicalColorPosition
    cfg = cfg.copy(equalizer3DAnimationMode = Equalizer3DAnimationMode.OCEAN_WAVE)
    engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = musicFeed, hasAudioSession = true)
    assertTrue(engine.musicalColorPosition >= colorPosBeforeAnim)
    assertTrue(engine.oceanWaveBlend > 0f && engine.oceanWaveBlend < 1f) // smooth crossfade, no snap jump
  }

  @Test
  fun `all 12 visualizers render with Arcoíris Musical and 3D Equalizer supports all 4 combinations`() {
    val bmp = Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val state = EffectRenderState()
    val geometry = testGeometry()
    val engine = EffectAnimationEngine()

    for (fx in VisualizerEffect.entries) {
      engine.setEffect(fx, snapImmediately = true)
      val cfg = EffectConfiguration.defaultFor(fx).copy(colorMode = VisualizerColorMode.MUSICAL_RAINBOW)
      engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = musicFeed, hasAudioSession = true)
      EffectRenderer.drawUnified(
        canvas = canvas, state = state, engine = engine, geometry = geometry, config = cfg,
        primaryArgb = Color.MAGENTA, secondaryArgb = Color.CYAN, accentArgb = Color.BLUE, glowArgb = Color.WHITE,
        syncEnabled = true, isPreview = false, lightingSettings = MusicVisualizationSettings.Default,
      )
    }

    // Verify all 4 independent combinations on 3D Equalizer
    engine.setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    for (anim in Equalizer3DAnimationMode.entries) {
      for (color in VisualizerColorMode.entries) {
        val cfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D).copy(
          equalizer3DAnimationMode = anim,
          colorMode = color,
        )
        engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = musicFeed, hasAudioSession = true)
        EffectRenderer.drawUnified(
          canvas = canvas, state = state, engine = engine, geometry = geometry, config = cfg,
          primaryArgb = Color.MAGENTA, secondaryArgb = Color.CYAN, accentArgb = Color.BLUE, glowArgb = Color.WHITE,
          syncEnabled = true, isPreview = false, lightingSettings = MusicVisualizationSettings.Default,
        )
      }
    }
    bmp.recycle()
  }

  @Test
  fun `config sheet exposes independent color and animation chips for 3D Equalizer and color chips for other effects`() {
    var currentEffect by mutableStateOf(VisualizerEffect.EQUALIZER_3D)
    var cfg by mutableStateOf(EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        EffectConfigSheetContent(
          effect = currentEffect,
          config = cfg,
          isPlaying = false,
          syncEnabled = false,
          activePalette = EdgeVisualPalette.NormalEffect,
          onToggleFeature = {},
          onApplyPreset = {},
          onUpdateTuning = { _, _, _, _ -> },
          onUpdateColorMode = { mode -> cfg = cfg.copy(colorMode = mode) },
          onUpdateEqualizer3DAnimationMode = { anim -> cfg = cfg.copy(equalizer3DAnimationMode = anim) },
          onResetDefaults = {},
          onReadFeatures = {},
          onDismiss = {},
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("color_mode_chip_original").assertExists()
    composeTestRule.onNodeWithTag("color_mode_chip_musical_rainbow").assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(VisualizerColorMode.MUSICAL_RAINBOW, cfg.colorMode)
    assertEquals(Equalizer3DAnimationMode.NORMAL, cfg.equalizer3DAnimationMode)

    composeTestRule.onNodeWithTag("eq3d_anim_chip_normal").assertExists()
    composeTestRule.onNodeWithTag("eq3d_anim_chip_ocean_wave").assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(Equalizer3DAnimationMode.OCEAN_WAVE, cfg.equalizer3DAnimationMode)
    assertEquals(VisualizerColorMode.MUSICAL_RAINBOW, cfg.colorMode)

    // Other visualizers keep Arcoíris Musical selector while hiding 3D Equalizer animation mode chips
    composeTestRule.runOnIdle {
      currentEffect = VisualizerEffect.WAVEFORM
      cfg = EffectConfiguration.defaultFor(VisualizerEffect.WAVEFORM)
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("color_mode_chip_musical_rainbow").assertExists()
    composeTestRule.onNodeWithTag("eq3d_anim_chip_ocean_wave").assertDoesNotExist()
  }
}
