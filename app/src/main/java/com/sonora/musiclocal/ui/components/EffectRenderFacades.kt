package com.sonora.musiclocal.ui.components

import android.graphics.Canvas
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.ui.util.ScreenShapeGeometry
import com.sonora.musiclocal.ui.util.ScreenShapeManager

/**
 * Thin facade calling the exact same [EffectRenderer.drawUnified] for effect preview cards so
 * previews faithfully mirror geometry, motion, speed, colors, and musical responses of the real
 * edge visualizer and overlay.
 */
object EffectPreviewRenderer {
  fun draw(
    canvas: Canvas,
    state: EffectRenderState,
    engine: EffectAnimationEngine,
    widthPx: Float,
    heightPx: Float,
    config: EffectConfiguration,
    primaryArgb: Int,
    secondaryArgb: Int,
    accentArgb: Int,
    glowArgb: Int,
    syncEnabled: Boolean,
    density: Float = 2f,
    lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  ) {
    if (widthPx <= 10f || heightPx <= 10f) return
    val geometry: ScreenShapeGeometry =
      ScreenShapeManager.compute(
        widthPx = widthPx,
        heightPx = heightPx,
        density = density,
        topLeftRadiusPx = minOf(widthPx, heightPx) * 0.16f,
        topRightRadiusPx = minOf(widthPx, heightPx) * 0.16f,
        bottomRightRadiusPx = minOf(widthPx, heightPx) * 0.16f,
        bottomLeftRadiusPx = minOf(widthPx, heightPx) * 0.16f,
        insetLeftPx = 4f,
        insetTopPx = 4f,
        insetRightPx = 4f,
        insetBottomPx = 4f,
        isPreview = true,
      )
    EffectRenderer.drawUnified(
      canvas = canvas,
      state = state,
      engine = engine,
      geometry = geometry,
      config = config,
      primaryArgb = primaryArgb,
      secondaryArgb = secondaryArgb,
      accentArgb = accentArgb,
      glowArgb = glowArgb,
      syncEnabled = syncEnabled,
      isPreview = true,
      lightingSettings = lightingSettings,
    )
  }
}

/**
 * Thin facade calling the exact same [EffectRenderer.drawUnified] for the single continuous
 * `WindowManager` overlay window.
 */
object EffectOverlayRenderer {
  fun draw(
    canvas: Canvas,
    state: EffectRenderState,
    engine: EffectAnimationEngine,
    geometry: ScreenShapeGeometry,
    config: EffectConfiguration,
    primaryArgb: Int,
    secondaryArgb: Int,
    accentArgb: Int,
    glowArgb: Int,
    syncEnabled: Boolean,
    lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  ) {
    EffectRenderer.drawUnified(
      canvas = canvas,
      state = state,
      engine = engine,
      geometry = geometry,
      config = config,
      primaryArgb = primaryArgb,
      secondaryArgb = secondaryArgb,
      accentArgb = accentArgb,
      glowArgb = glowArgb,
      syncEnabled = syncEnabled,
      isPreview = false,
      lightingSettings = lightingSettings,
    )
  }
}
