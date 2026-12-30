package com.sonora.musiclocal.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.view.Choreographer
import android.view.View
import androidx.compose.ui.graphics.toArgb
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.EffectOverlayRenderer
import com.sonora.musiclocal.ui.components.EffectRenderState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.ScreenShapeGeometry
import com.sonora.musiclocal.ui.util.ScreenShapeManager
import kotlin.math.roundToInt

/**
 * Single continuous hardware-accelerated, non-touchable, non-focusable translucent `View`
 * rendered inside [android.view.WindowManager] (`TYPE_APPLICATION_OVERLAY`).
 *
 * - Draws ONE continuous rounded neon frame wrapping the status bar, navigation bar, and physical
 *   corners using [ScreenShapeManager.fromView] (real API 31+ `WindowInsets.getRoundedCorner`).
 * - Shares the exact same [EffectAnimationEngine] and [EffectOverlayRenderer] pipeline as
 *   previews and in-app mode.
 * - Never intercepts touches or gestures, never hides system icons, never recreates on theme change.
 */
class EdgeOverlayView(
  context: Context,
  private val onReadFeatures: (MusicalFeatureState) -> Unit,
) : View(context), Choreographer.FrameCallback {

  private val choreographer: Choreographer = Choreographer.getInstance()
  private var isAnimating: Boolean = false
  private var lastFrameNanos: Long = 0L

  private var syncEnabled: Boolean = false
  private var currentEffect: VisualizerEffect = VisualizerEffect.EQUALIZER
  private var currentConfig: EffectConfiguration = EffectConfiguration.defaultFor(currentEffect)
  private var lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default
  private var hasAudioSession: Boolean = true
  private var lastCoverPalette: EdgeVisualPalette = EdgeVisualPalette.DefaultSonoraSync
  private var videoSyncPalette: EdgeVisualPalette? = null
  private var cachedGeometry: ScreenShapeGeometry? = null

  // Smoothly interpolated RGB palette (zero-allocation lerping)
  private val curPrimary = FloatArray(3)
  private val curSecondary = FloatArray(3)
  private val curAccent = FloatArray(3)
  private val curGlow = FloatArray(3)

  private val tgtPrimary = FloatArray(3)
  private val tgtSecondary = FloatArray(3)
  private val tgtAccent = FloatArray(3)
  private val tgtGlow = FloatArray(3)

  private val engine = EffectAnimationEngine()
  private val renderState = EffectRenderState()

  init {
    setWillNotDraw(false)
    isClickable = false
    isFocusable = false
    isFocusableInTouchMode = false
    setBackgroundColor(Color.TRANSPARENT)
    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

    val initial = EdgeVisualPalette.defaultForEffect(currentEffect)
    copyPaletteTo(initial, curPrimary, curSecondary, curAccent, curGlow)
    copyPaletteTo(initial, tgtPrimary, tgtSecondary, tgtAccent, tgtGlow)
  }

  private fun resolveEffectiveTargetPalette(): EdgeVisualPalette =
    videoSyncPalette
      ?: if (syncEnabled || currentConfig.colorMode == VisualizerColorMode.MUSICAL_RAINBOW) lastCoverPalette
      else EdgeVisualPalette.defaultForEffect(currentEffect)

  private fun applyTargetPalette(snapImmediately: Boolean) {
    val target = resolveEffectiveTargetPalette()
    engine.setSourcePalette(target)
    copyPaletteTo(target, tgtPrimary, tgtSecondary, tgtAccent, tgtGlow)
    if (snapImmediately) {
      copyPaletteTo(target, curPrimary, curSecondary, curAccent, curGlow)
      renderState.cachedW = -1f
    }
  }

  fun setEffectAndConfig(
    effect: VisualizerEffect,
    config: EffectConfiguration,
    snapImmediately: Boolean = false,
  ) {
    currentEffect = effect
    currentConfig = config
    engine.setEffect(effect, snapImmediately = snapImmediately)
    if (!syncEnabled && videoSyncPalette == null) {
      applyTargetPalette(snapImmediately = snapImmediately)
    }
    invalidate()
  }

  fun setEffect(effect: VisualizerEffect) {
    currentEffect = effect
    engine.setEffect(effect, snapImmediately = false)
    if (!syncEnabled && videoSyncPalette == null) {
      applyTargetPalette(snapImmediately = false)
    }
    invalidate()
  }

  fun setConfiguration(config: EffectConfiguration) {
    currentConfig = config
    applyTargetPalette(snapImmediately = false)
    invalidate()
  }

  fun setLightingSettings(settings: MusicVisualizationSettings) {
    lightingSettings = settings
    invalidate()
  }

  fun setHasAudioSession(hasSession: Boolean) {
    hasAudioSession = hasSession
    invalidate()
  }

  fun setVideoSyncPalette(palette: EdgeVisualPalette?, snapImmediately: Boolean = false) {
    videoSyncPalette = palette
    applyTargetPalette(snapImmediately = snapImmediately)
    invalidate()
  }

  fun setPaletteState(syncEnabled: Boolean, coverPalette: EdgeVisualPalette, snapImmediately: Boolean = false) {
    this.syncEnabled = syncEnabled
    this.lastCoverPalette = coverPalette
    applyTargetPalette(snapImmediately = snapImmediately)
    invalidate()
  }

  fun startAnimating() {
    if (isAnimating) return
    isAnimating = true
    lastFrameNanos = 0L
    choreographer.postFrameCallback(this)
  }

  fun stopAnimating() {
    if (!isAnimating) return
    isAnimating = false
    lastFrameNanos = 0L
    choreographer.removeFrameCallback(this)
    invalidate()
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    cachedGeometry = null
    renderState.cachedW = -1f
  }

  override fun onConfigurationChanged(newConfig: Configuration?) {
    super.onConfigurationChanged(newConfig)
    cachedGeometry = null
    renderState.cachedW = -1f
    invalidate()
  }

  override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
    cachedGeometry = null
    return super.onApplyWindowInsets(insets)
  }

  override fun onDetachedFromWindow() {
    stopAnimating()
    super.onDetachedFromWindow()
  }

  override fun doFrame(frameTimeNanos: Long) {
    if (!isAnimating) return

    val dtSec =
      if (lastFrameNanos == 0L) 1f / 60f
      else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
    lastFrameNanos = frameTimeNanos

    engine.step(
      dtSecRaw = dtSec,
      isPlaying = true,
      config = currentConfig,
      readRawFeatures = onReadFeatures,
      isPreviewFallbackWhenPaused = false,
      lightingSettings = lightingSettings,
      hasAudioSession = hasAudioSession,
    )

    val colorRate = if (videoSyncPalette != null) 7.5f else 5.2f
    val colorAlpha = (dtSec * colorRate).coerceIn(0.03f, 0.42f)
    lerpChannel(curPrimary, tgtPrimary, colorAlpha)
    lerpChannel(curSecondary, tgtSecondary, colorAlpha)
    lerpChannel(curAccent, tgtAccent, colorAlpha)
    lerpChannel(curGlow, tgtGlow, colorAlpha)

    invalidate()
    choreographer.postFrameCallback(this)
  }

  override fun onDraw(canvas: Canvas) {
    if (!isAnimating && engine.activityAlpha <= 0.01f) return
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val geometry =
      cachedGeometry?.takeIf { it.widthPx == w && it.heightPx == h }
        ?: ScreenShapeManager.fromView(this).also { cachedGeometry = it }
    if (!geometry.isValid) return

    EffectOverlayRenderer.draw(
      canvas = canvas,
      state = renderState,
      engine = engine,
      geometry = geometry,
      config = currentConfig,
      primaryArgb = rgbToArgb(curPrimary),
      secondaryArgb = rgbToArgb(curSecondary),
      accentArgb = rgbToArgb(curAccent),
      glowArgb = rgbToArgb(curGlow),
      syncEnabled = syncEnabled || videoSyncPalette != null,
      lightingSettings = lightingSettings,
    )
  }

  private fun copyPaletteTo(
    palette: EdgeVisualPalette,
    p: FloatArray,
    s: FloatArray,
    a: FloatArray,
    g: FloatArray,
  ) {
    unpackRgb(palette.primary.toArgb(), p)
    unpackRgb(palette.secondary.toArgb(), s)
    unpackRgb(palette.accent.toArgb(), a)
    unpackRgb(palette.glow.toArgb(), g)
  }

  private fun unpackRgb(argb: Int, out: FloatArray) {
    out[0] = ((argb ushr 16) and 0xFF) / 255f
    out[1] = ((argb ushr 8) and 0xFF) / 255f
    out[2] = (argb and 0xFF) / 255f
  }

  private fun lerpChannel(cur: FloatArray, tgt: FloatArray, alpha: Float) {
    cur[0] += (tgt[0] - cur[0]) * alpha
    cur[1] += (tgt[1] - cur[1]) * alpha
    cur[2] += (tgt[2] - cur[2]) * alpha
  }

  private fun rgbToArgb(rgb: FloatArray): Int {
    val r = (rgb[0] * 255f).roundToInt().coerceIn(0, 255)
    val g = (rgb[1] * 255f).roundToInt().coerceIn(0, 255)
    val b = (rgb[2] * 255f).roundToInt().coerceIn(0, 255)
    return Color.rgb(r, g, b)
  }
}
