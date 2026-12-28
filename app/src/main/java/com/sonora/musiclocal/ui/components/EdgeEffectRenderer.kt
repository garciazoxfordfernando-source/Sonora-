package com.sonora.musiclocal.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.ui.util.ScreenShapeManager

/**
 * Legacy-compatible scratch state retained only for backwards compatibility with existing callers.
 * All rendering now executes inside the single unified [EffectRenderer].
 */
class EdgeRenderState {
  val effectState = EffectRenderState()
  val engine = EffectAnimationEngine()
  val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  val rect = RectF()
  val path = Path()
}

/**
 * Thin compatibility bridge delegating all calls straight to the single unified [EffectRenderer]
 * and [EffectPreviewRenderer] pipeline (zero duplicated rendering logic).
 */
object EdgeEffectRenderer {

  fun drawEdgeEffect(
    canvas: Canvas,
    state: EdgeRenderState,
    effect: VisualizerEffect,
    metrics: EdgeVisualizerMetrics,
    widthPx: Float,
    heightPx: Float,
    smoothedBars: FloatArray,
    frame: AudioVisualFrameBuffer,
    primaryArgb: Int,
    secondaryArgb: Int,
    accentArgb: Int,
    glowArgb: Int,
    syncEnabled: Boolean,
    activityAlpha: Float,
    phaseTimeSec: Float,
  ) {
    if (!metrics.isValid || activityAlpha <= 0.01f) return
    val geometry =
      ScreenShapeManager.compute(
        widthPx = widthPx,
        heightPx = heightPx,
        density = 2f,
      )
    val config = EffectConfiguration.defaultFor(effect)
    state.engine.setEffect(effect, snapImmediately = true)
    state.engine.step(
      dtSecRaw = 1f / 60f,
      isPlaying = true,
      config = config,
      readRawFeatures = { out ->
        out.copyFrom(frame.features)
        if (out.overall <= 0f) {
          out.bass = frame.bass
          out.mid = frame.mid
          out.high = frame.high
          out.overall = frame.overall
          out.impact = frame.beat
        }
        val sn = minOf(out.segments.size, smoothedBars.size)
        for (i in 0 until sn) out.segments[i] = smoothedBars[i]
      },
      isPreviewFallbackWhenPaused = false,
    )
    EffectRenderer.drawUnified(
      canvas = canvas,
      state = state.effectState,
      engine = state.engine,
      geometry = geometry,
      config = config,
      primaryArgb = primaryArgb,
      secondaryArgb = secondaryArgb,
      accentArgb = accentArgb,
      glowArgb = glowArgb,
      syncEnabled = syncEnabled,
      isPreview = false,
    )
  }

  fun drawPreview(
    canvas: Canvas,
    state: EdgeRenderState,
    effect: VisualizerEffect,
    widthPx: Float,
    heightPx: Float,
    smoothedBars: FloatArray,
    frame: AudioVisualFrameBuffer,
    primaryArgb: Int,
    secondaryArgb: Int,
    accentArgb: Int,
    glowArgb: Int,
    phaseTimeSec: Float,
  ) {
    val config = EffectConfiguration.defaultFor(effect)
    state.engine.setEffect(effect, snapImmediately = true)
    state.engine.step(
      dtSecRaw = 1f / 60f,
      isPlaying = frame.overall > 0.01f,
      config = config,
      readRawFeatures = { out ->
        out.copyFrom(frame.features)
        if (out.overall <= 0f) {
          out.bass = frame.bass
          out.mid = frame.mid
          out.high = frame.high
          out.overall = frame.overall
          out.impact = frame.beat
        }
        val sn = minOf(out.segments.size, smoothedBars.size)
        for (i in 0 until sn) out.segments[i] = smoothedBars[i]
      },
      isPreviewFallbackWhenPaused = true,
    )
    EffectPreviewRenderer.draw(
      canvas = canvas,
      state = state.effectState,
      engine = state.engine,
      widthPx = widthPx,
      heightPx = heightPx,
      config = config,
      primaryArgb = primaryArgb,
      secondaryArgb = secondaryArgb,
      accentArgb = accentArgb,
      glowArgb = glowArgb,
      syncEnabled = false,
    )
  }

  fun lerpArgb(a: Int, b: Int, tRaw: Float): Int = EffectRenderer.lerpArgb(a, b, tRaw)

  fun applyAlpha(argb: Int, alpha: Float): Int = EffectRenderer.applyAlpha(argb, alpha)
}
