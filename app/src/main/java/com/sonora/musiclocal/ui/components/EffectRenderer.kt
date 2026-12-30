package com.sonora.musiclocal.ui.components

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.ui.util.ScreenShapeGeometry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Reusable zero-allocation scratch state for [EffectRenderer].
 */
class EffectRenderState {
  val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  val strokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  val glowStrokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  val perimeterPath = Path()
  val workPath = Path()
  val auxPath = Path()
  val pathMeasure = PathMeasure()
  val rect = RectF()
  val pos = FloatArray(2)
  val tan = FloatArray(2)
  var normalX: Float = 0f
  var normalY: Float = 0f
  val colorStops = IntArray(5)

  var cachedW: Float = -1f
  var cachedH: Float = -1f
  var cachedP: Int = 0
  var cachedS: Int = 0
  var cachedA: Int = 0
  var cachedG: Int = 0
  var perimeterGradient: LinearGradient? = null
}

/**
 * Single unified renderer powering ALL 12 Sonora visual effects along ONE continuous rounded
 * perimeter [Path] matching the device's real corners and system bars.
 *
 * Used identically by:
 * - [EffectOverlayRenderer] (single transparent `WindowManager` overlay)
 * - In-app `EdgeMusicVisualizerOverlay`
 * - [EffectPreviewRenderer] (catalog previews inside rounded phone frames)
 *
 * Zero per-frame heap allocations. Modern neon aesthetic without excessive particle clutter.
 */
object EffectRenderer {

  fun drawUnified(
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
    isPreview: Boolean = false,
    lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  ) {
    if (!geometry.isValid || engine.activityAlpha <= 0.01f) return

    val glowScale = config.glowLevel.coerceIn(0.15f, 1.0f)
    val activity = engine.activityAlpha

    // Modulate palette organically using enabled musical features (never random jumps)
    val vocalTint = (engine.smVocals * 0.65f).coerceIn(0f, 1f)
    val impactTint = (engine.smImpact * 0.65f).coerceIn(0f, 1f)
    val melodyTint = (engine.smMelody * 0.55f).coerceIn(0f, 1f)

    val isMusicalRainbow =
      config.colorMode == VisualizerColorMode.MUSICAL_RAINBOW && engine.sourceSwatchCount > 0
    val livePrimary =
      when {
        isMusicalRainbow -> engine.rainbowPrimaryArgb
        syncEnabled -> lerpArgb(primaryArgb, glowArgb, maxOf(impactTint * 0.7f, vocalTint * 0.5f))
        else -> lerpArgb(primaryArgb, glowArgb, impactTint * 0.35f)
      }
    val liveSecondary =
      when {
        isMusicalRainbow -> engine.rainbowSecondaryArgb
        syncEnabled -> lerpArgb(secondaryArgb, accentArgb, melodyTint)
        else -> secondaryArgb
      }
    val liveAccent =
      when {
        isMusicalRainbow -> engine.rainbowAccentArgb
        syncEnabled -> lerpArgb(accentArgb, glowArgb, (engine.smHigh * 0.55f + vocalTint * 0.35f).coerceIn(0f, 1f))
        else -> accentArgb
      }
    val liveGlow = if (isMusicalRainbow) engine.rainbowGlowArgb else glowArgb

    // Build ONE continuous rounded contour following real hardware corners & system bars
    geometry.buildContinuousPerimeterPath(state.perimeterPath, state.rect, inset = 0f)
    ensureGradient(state, geometry, livePrimary, liveSecondary, liveAccent, liveGlow)

    // Optional ambient continuous background glow halo (controlled in Settings -> MUSIC VISUALIZATION)
    val reactiveLift =
      if (lightingSettings.reactiveLightingEnabled) engine.lighting.combinedGlow * 0.32f else 0f
    val coreAlpha = ((0.36f + engine.smOverall * 0.46f + engine.smImpact * 0.18f) * activity).coerceIn(0f, 0.96f)

    if (lightingSettings.backgroundGlowEnabled) {
      val ambientAlpha =
        ((0.14f + engine.smEnergy * 0.28f + engine.smImpact * 0.18f + engine.smVocals * 0.20f + reactiveLift) *
          glowScale *
          activity).coerceIn(0f, 0.78f)
      val outerHaloW = geometry.glowThicknessPx * (0.48f + engine.smOverall * 0.24f + engine.smTransition * 0.16f)
      state.glowStrokePaint.shader = state.perimeterGradient
      state.glowStrokePaint.strokeWidth = outerHaloW
      state.glowStrokePaint.alpha = (ambientAlpha * 0.36f * 255f).roundToInt().coerceIn(0, 255)
      canvas.drawPath(state.perimeterPath, state.glowStrokePaint)

      state.glowStrokePaint.strokeWidth = outerHaloW * 0.45f
      state.glowStrokePaint.alpha = (ambientAlpha * 0.58f * 255f).roundToInt().coerceIn(0, 255)
      canvas.drawPath(state.perimeterPath, state.glowStrokePaint)
    }

    // Optional crisp inner perimeter border lighting filament
    if (lightingSettings.borderLightingEnabled) {
      state.strokePaint.shader = state.perimeterGradient
      state.strokePaint.strokeWidth = (geometry.lineStrokePx * (0.85f + engine.smImpact * 0.45f))
      state.strokePaint.alpha = (coreAlpha * 255f).roundToInt().coerceIn(0, 255)
      canvas.drawPath(state.perimeterPath, state.strokePaint)
    }
    state.strokePaint.shader = null
    state.glowStrokePaint.shader = null

    // Measure continuous path once for all path-hugging effects
    state.pathMeasure.setPath(state.perimeterPath, true)
    val pathLen = state.pathMeasure.length.coerceAtLeast(1f)

    val verticalIntensity =
      config.verticalAnimationIntensity
        .let { if (it.isFinite()) it else 1.0f }
        .coerceIn(0f, 1f)

    // Cross-fade smoothly if user switched effects
    val prev = engine.previousEffect
    val p = engine.effectTransitionProgress
    if (prev != null && p < 1f) {
      drawSpecificEffect(
        canvas, state, engine, geometry, pathLen, prev,
        livePrimary, liveSecondary, liveAccent, liveGlow,
        alpha = coreAlpha * (1f - p),
        glowScale = glowScale,
        isPreview = isPreview,
        lightingSettings = lightingSettings,
        verticalAnimationIntensity = verticalIntensity,
      )
      drawSpecificEffect(
        canvas, state, engine, geometry, pathLen, engine.activeEffect,
        livePrimary, liveSecondary, liveAccent, liveGlow,
        alpha = coreAlpha * p,
        glowScale = glowScale,
        isPreview = isPreview,
        lightingSettings = lightingSettings,
        verticalAnimationIntensity = verticalIntensity,
      )
    } else {
      drawSpecificEffect(
        canvas, state, engine, geometry, pathLen, engine.activeEffect,
        livePrimary, liveSecondary, liveAccent, liveGlow,
        alpha = coreAlpha,
        glowScale = glowScale,
        isPreview = isPreview,
        lightingSettings = lightingSettings,
        verticalAnimationIntensity = verticalIntensity,
      )
    }
  }

  private fun drawSpecificEffect(
    canvas: Canvas,
    state: EffectRenderState,
    engine: EffectAnimationEngine,
    g: ScreenShapeGeometry,
    pathLen: Float,
    effect: VisualizerEffect,
    cPrimary: Int,
    cSecondary: Int,
    cAccent: Int,
    cGlow: Int,
    alpha: Float,
    glowScale: Float,
    isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
    verticalAnimationIntensity: Float = 1.0f,
  ) {
    if (alpha <= 0.01f) return
    when (effect) {
      VisualizerEffect.EQUALIZER ->
        drawPerimeterEqualizer(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.WAVEFORM ->
        drawPerimeterWaveform(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.SPECTRUM_CIRCLE ->
        drawSpectrumCircle(canvas, state, engine, g, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.MIRROR ->
        drawPerimeterMirror(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.FREQUENCY_LINE ->
        drawFrequencyLine(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.PULSE_RINGS ->
        drawPulseRings(canvas, state, engine, g, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.RADIAL_SPECTRUM ->
        drawRadialSpectrum(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.AUDIO_DOTS ->
        drawAudioDots(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.FLOW_WAVE ->
        drawFlowWave(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.EQUALIZER_3D ->
        drawEqualizer3D(canvas, state, engine, g, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings, verticalAnimationIntensity)
      VisualizerEffect.NEON_GRID ->
        drawNeonGrid(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
      VisualizerEffect.AURORA_FLOW ->
        drawAuroraFlow(canvas, state, engine, g, pathLen, cPrimary, cSecondary, cAccent, cGlow, alpha, glowScale, isPreview, lightingSettings)
    }
  }

  private fun reactiveLum(
    engine: EffectAnimationEngine,
    lightingSettings: MusicVisualizationSettings,
    bandPosition: Float = 0.5f,
  ): Float =
    if (lightingSettings.reactiveLightingEnabled) {
      engine.lighting.luminanceForBandPosition(bandPosition)
    } else {
      0f
    }

  /**
   * Computes the inward-pointing unit normal at distance [dist] along the clockwise perimeter path.
   */
  private fun sampleInwardNormal(state: EffectRenderState, dist: Float) {
    state.pathMeasure.getPosTan(dist, state.pos, state.tan)
    // CW screen-space tangent (tx, ty) has inward normal (-ty, tx) — zero allocation
    state.normalX = -state.tan[1]
    state.normalY = state.tan[0]
  }

  private fun bandOrFeatureEnergy(engine: EffectAnimationEngine, idx: Int, phaseOffset: Float = 0f): Float {
    val bn = engine.smoothedBands.size
    val band = engine.smoothedBands[(idx % bn).coerceAtLeast(0)]
    val bar = engine.smoothedBars[(idx % engine.smoothedBars.size).coerceAtLeast(0)]
    val vocalLift = engine.smVocals * (0.28f + 0.16f * sin(engine.phaseTimeSec * 4.5f + phaseOffset))
    val rhythmLift = engine.smRhythm * 0.16f * (0.5f + 0.5f * cos((engine.smTempoPhase * 2f * PI).toFloat() + phaseOffset))
    return (band * 0.45f + bar * 0.35f + vocalLift + rhythmLift + engine.smImpact * 0.16f).coerceIn(0f, 1f)
  }

  // 1. EQUALIZER — crisp rounded neon bars hugging the continuous rounded perimeter
  private fun drawPerimeterEqualizer(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val count = if (isPreview) 40 else 72
    val step = pathLen / count
    val bw = (step * 0.42f).coerceIn(1.8f, g.lineStrokePx * 2.1f)
    state.strokePaint.strokeWidth = bw
    state.glowStrokePaint.strokeWidth = bw * 2.3f

    for (i in 0 until count) {
      val d = i * step + step * 0.5f
      sampleInwardNormal(state, d)
      val nx = state.normalX
      val ny = state.normalY
      val x0 = state.pos[0]
      val y0 = state.pos[1]
      val t = i.toFloat() / count
      val e = bandOrFeatureEnergy(engine, i, i * 0.35f)
      val lum = reactiveLum(engine, lightingSettings, t)
      val len = g.clampDepth((e * 0.85f + lum * 0.22f).coerceIn(0f, 1f))
      val col = tripleLerp(cP, cS, cA, t)

      state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.18f + lum * 0.42f + e * 0.25f) * glowScale).coerceIn(0f, 0.85f))
      canvas.drawLine(x0, y0, x0 + nx * len, y0 + ny * len, state.glowStrokePaint)

      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, (e * 0.32f + lum * 0.42f).coerceIn(0f, 0.9f)), (alpha * (0.72f + lum * 0.28f)).coerceIn(0f, 1f))
      canvas.drawLine(x0, y0, x0 + nx * len, y0 + ny * len, state.strokePaint)
    }
  }

  // 2. WAVEFORM — dual continuous traveling harmonic silk waves wrapping the rounded contour
  private fun drawPerimeterWaveform(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val steps = if (isPreview) 72 else 128
    val t = engine.phaseTimeSec
    for (layer in 0..1) {
      val bandLum = reactiveLum(engine, lightingSettings, if (layer == 0) 0.25f else 0.78f)
      state.workPath.reset()
      val dir = if (layer == 0) 1f else -1f
      val freq1 = if (layer == 0) 14f else 22f
      val spd = if (layer == 0) 4.2f else 5.8f
      for (i in 0..steps) {
        val frac = (i % steps).toFloat() / steps
        val d = frac * pathLen
        sampleInwardNormal(state, d)
        val nx = state.normalX
        val ny = state.normalY
        val env = bandOrFeatureEnergy(engine, i, frac * 8f)
        val wave = (sin((frac * freq1 * PI * 2f + t * spd * dir).toDouble()).toFloat() * 0.5f + 0.5f)
        val depth = g.clampDepth((env * 0.62f + engine.smMelody * 0.24f + engine.smVocals * 0.22f + bandLum * 0.18f) * wave * (if (layer == 0) 0.94f else 0.68f))
        val px = state.pos[0] + nx * depth
        val py = state.pos[1] + ny * depth
        if (i == 0) state.workPath.moveTo(px, py) else state.workPath.lineTo(px, py)
      }
      state.workPath.close()
      val col = if (layer == 0) cP else cA
      state.glowStrokePaint.strokeWidth = g.lineStrokePx * (if (layer == 0) 3.4f else 2.4f) * (0.85f + bandLum * 0.35f)
      state.glowStrokePaint.color = applyAlpha(lerpArgb(col, cG, 0.35f + bandLum * 0.35f), (alpha * (0.20f + bandLum * 0.36f) * glowScale).coerceIn(0f, 0.8f))
      canvas.drawPath(state.workPath, state.glowStrokePaint)
      state.strokePaint.strokeWidth = g.lineStrokePx * (if (layer == 0) 1.25f else 0.85f)
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, bandLum * 0.32f), (alpha * (if (layer == 0) 0.88f else 0.72f)).coerceIn(0f, 1f))
      canvas.drawPath(state.workPath, state.strokePaint)
    }
  }

  // 3. SPECTRUM CIRCLE (RESTORED): luminous curved spectral arcs framing screen corners & center aura
  private fun drawSpectrumCircle(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val l = g.insetLeftPx
    val t = g.insetTopPx
    val r = g.widthPx - g.insetRightPx
    val b = g.heightPx - g.insetBottomPx
    val minDim = minOf((r - l).coerceAtLeast(10f), (b - t).coerceAtLeast(10f))
    val baseRadius = (minDim * (if (isPreview) 0.22f else 0.16f)).coerceAtLeast(14f)
    val barsPerCorner = if (isPreview) 6 else 10
    val arcSpanDeg = 82f
    val segStepDeg = arcSpanDeg / barsPerCorner
    val rotShift = (engine.phaseTimeSec * 12f) % segStepDeg

    // Draw corner quarter-circle spectral arcs with reactive bass/mid/high luminance
    state.strokePaint.strokeWidth = (g.lineStrokePx * (if (isPreview) 1.15f else 1.45f)).coerceIn(1.8f, 6f)
    state.glowStrokePaint.strokeWidth = state.strokePaint.strokeWidth * 2.2f

    for (corner in 0..3) {
      val cx = if (corner == 0 || corner == 3) l else r
      val cy = if (corner <= 1) t else b
      val startAngleDeg = 4f + corner * 90f
      val cornerLum = reactiveLum(engine, lightingSettings, corner / 3f)
      val ringR = baseRadius * (0.76f + engine.smBass * 0.22f + cornerLum * 0.14f)
      state.rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
      state.strokePaint.color = applyAlpha(lerpArgb(cP, cS, corner / 3f), (alpha * (0.40f + cornerLum * 0.45f)).coerceIn(0f, 0.95f))
      canvas.drawArc(state.rect, startAngleDeg, arcSpanDeg, false, state.strokePaint)

      for (i in 0 until barsPerCorner) {
        val bandFrac = i.toFloat() / (barsPerCorner - 1).coerceAtLeast(1)
        val e = bandOrFeatureEnergy(engine, corner * 3 + i, corner * 0.9f + i * 0.3f)
        val lum = reactiveLum(engine, lightingSettings, bandFrac)
        val angleRad = Math.toRadians((startAngleDeg + i * segStepDeg + rotShift * 0.18f).toDouble())
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val radialLen = g.clampDepth((0.18f + e * 0.72f + lum * 0.20f).coerceIn(0f, 1f)) * (if (isPreview) 0.9f else 1.0f)
        val x0 = cx + cosA * ringR
        val y0 = cy + sinA * ringR
        val x1 = cx + cosA * (ringR + radialLen)
        val y1 = cy + sinA * (ringR + radialLen)
        val col = tripleLerp(cP, cS, cA, bandFrac)

        if (lum > 0.04f) {
          state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.16f + lum * 0.40f) * glowScale).coerceIn(0f, 0.78f))
          canvas.drawLine(x0, y0, x1, y1, state.glowStrokePaint)
        }
        state.strokePaint.color = applyAlpha(lerpArgb(col, cG, lum * 0.48f), (alpha * (0.58f + e * 0.30f + lum * 0.24f)).coerceIn(0f, 1f))
        canvas.drawLine(x0, y0, x1, y1, state.strokePaint)
      }
    }

    // Center subtle circular spectrum ring in preview or low-opacity ambient halo on full screen
    if (isPreview) {
      val mcx = (l + r) * 0.5f
      val mcy = (t + b) * 0.5f
      val midR = minDim * 0.26f
      val centerLum = reactiveLum(engine, lightingSettings, 0.5f)
      state.glowStrokePaint.strokeWidth = g.lineStrokePx * 2.4f
      state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.18f + centerLum * 0.36f) * glowScale).coerceIn(0f, 0.72f))
      canvas.drawCircle(mcx, mcy, midR, state.glowStrokePaint)
      val spokes = 20
      state.strokePaint.strokeWidth = (g.lineStrokePx * 0.95f).coerceIn(1.5f, 3.6f)
      for (s in 0 until spokes) {
        val f = s.toFloat() / spokes
        val ang = f * 2.0 * PI + engine.phaseTimeSec * 0.35
        val e = bandOrFeatureEnergy(engine, s, s * 0.2f)
        val rOut = midR + (e * 0.85f + centerLum * 0.22f) * (minDim * 0.14f)
        val col = tripleLerp(cP, cS, cA, f)
        state.strokePaint.color = applyAlpha(lerpArgb(col, cG, centerLum * 0.4f), alpha * 0.88f)
        canvas.drawLine(
          mcx + cos(ang).toFloat() * midR,
          mcy + sin(ang).toFloat() * midR,
          mcx + cos(ang).toFloat() * rOut,
          mcy + sin(ang).toFloat() * rOut,
          state.strokePaint,
        )
      }
    }
  }

  // 3. NEON GRID (NEW — replaces Spectrum Circle): dynamic glowing geometric lattice wrapping edges
  private fun drawNeonGrid(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val cols = if (isPreview) 28 else 48
    val step = pathLen / cols
    val shift = ((engine.phaseTimeSec * 0.55f + engine.smTempoPhase * 0.35f) % 1f) * step
    val depthMax = g.bandThicknessPx * (0.58f + engine.smEnergy * 0.28f + engine.smImpact * 0.20f)
    val rail1 = depthMax * 0.45f
    val rail2 = depthMax * 0.92f
    val lightingOn = lightingSettings.reactiveLightingEnabled

    // Optional parallel inner neon rails following the real rounded screen contour
    if (lightingSettings.decorativeElementsEnabled) {
      val railBoost = if (lightingOn) engine.lighting.combinedGlow * 0.35f else 0f
      for (ringIdx in 0..1) {
        val inset = if (ringIdx == 0) rail1 else rail2
        g.buildContinuousPerimeterPath(state.workPath, state.rect, inset = inset)
        state.strokePaint.strokeWidth = g.lineStrokePx * (if (ringIdx == 0) 0.72f else 0.55f)
        state.strokePaint.color =
          applyAlpha(if (ringIdx == 0) cS else cA, (alpha * ((if (ringIdx == 0) 0.52f else 0.36f) + railBoost)).coerceIn(0f, 0.95f))
        canvas.drawPath(state.workPath, state.strokePaint)
      }
    }

    // Diagonal pulsing cross-struts + reactive luminous diamond intersection nodes
    state.strokePaint.strokeWidth = g.lineStrokePx * 0.55f
    val nodeR = (g.lineStrokePx * 0.95f).coerceIn(1.5f, 5f)
    for (i in 0 until cols) {
      val d0 = (i * step + shift) % pathLen
      val d1 = ((i + 1) * step + shift) % pathLen
      val bandPos = i.toFloat() / cols
      val e = bandOrFeatureEnergy(engine, i, i * 0.5f)
      val nodeLum = if (lightingOn) engine.lighting.luminanceForBandPosition(bandPos) else 0f
      val activeDepth = g.clampDepth(e * 0.95f)

      sampleInwardNormal(state, d0)
      val n0x = state.normalX
      val n0y = state.normalY
      val p0x = state.pos[0]
      val p0y = state.pos[1]
      sampleInwardNormal(state, d1)
      val n1x = state.normalX
      val n1y = state.normalY
      val p1x = state.pos[0]
      val p1y = state.pos[1]

      val col = tripleLerp(cP, cA, cS, (bandPos + engine.phaseTimeSec * 0.1f) % 1f)
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, nodeLum * 0.48f), alpha * (0.28f + e * 0.45f + nodeLum * 0.28f))
      canvas.drawLine(p0x, p0y, p1x + n1x * activeDepth, p1y + n1y * activeDepth, state.strokePaint)
      canvas.drawLine(p1x, p1y, p0x + n0x * activeDepth, p0y + n0y * activeDepth, state.strokePaint)

      if (e > 0.24f || nodeLum > 0.12f || i % 2 == 0) {
        val midX = (p0x + p1x) * 0.5f + ((n0x + n1x) * 0.5f) * activeDepth * 0.55f
        val midY = (p0y + p1y) * 0.5f + ((n0y + n1y) * 0.5f) * activeDepth * 0.55f
        if (lightingOn && nodeLum > 0.04f) {
          state.fillPaint.color = applyAlpha(cG, (alpha * (0.18f + nodeLum * 0.42f) * glowScale).coerceIn(0f, 0.72f))
          canvas.drawCircle(midX, midY, nodeR * (1.5f + nodeLum * 1.45f), state.fillPaint)
        }
        state.fillPaint.color = applyAlpha(lerpArgb(col, cG, 0.40f + nodeLum * 0.45f), (alpha * (0.42f + e * 0.35f + nodeLum * 0.25f)).coerceIn(0f, 1f))
        canvas.drawCircle(midX, midY, nodeR * (0.62f + e * 0.35f + nodeLum * 0.28f), state.fillPaint)

        // Optional micro-glint particles on high-energy peaks
        if (lightingSettings.particlesEnabled && nodeLum > 0.42f && i % 4 == 0) {
          val px = midX + n0x * activeDepth * 0.35f
          val py = midY + n0y * activeDepth * 0.35f
          state.fillPaint.color = applyAlpha(Color.WHITE, (alpha * nodeLum * 0.65f).coerceIn(0f, 0.75f))
          canvas.drawCircle(px, py, (nodeR * 0.42f).coerceIn(1.2f, 2.6f), state.fillPaint)
        }
      }
    }
  }

  // 4. MIRROR — dual-core mirrored neon prism dashes along the continuous perimeter
  private fun drawPerimeterMirror(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val count = if (isPreview) 34 else 60
    val step = pathLen / count
    val bw = (step * 0.46f).coerceIn(2f, g.lineStrokePx * 2.2f)
    state.strokePaint.strokeWidth = bw
    state.glowStrokePaint.strokeWidth = bw * 2.0f

    for (i in 0 until count) {
      val d = i * step + step * 0.5f
      val symIdx = abs(i - count / 2)
      val bandPos = (symIdx.toFloat() / (count / 2f)).coerceIn(0f, 1f)
      val e = bandOrFeatureEnergy(engine, symIdx, symIdx * 0.4f)
      val lum = reactiveLum(engine, lightingSettings, bandPos)
      val len = g.clampDepth((e * 0.88f + lum * 0.18f).coerceIn(0f, 1f))
      val innerLen = len * 0.54f
      val gap = g.lineStrokePx * 1.15f
      sampleInwardNormal(state, d)
      val nx = state.normalX
      val ny = state.normalY
      val x0 = state.pos[0]
      val y0 = state.pos[1]
      val col = lerpArgb(cP, cA, bandPos)

      // Primary anchored segment
      state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.18f + lum * 0.36f) * glowScale).coerceIn(0f, 0.8f))
      canvas.drawLine(x0, y0, x0 + nx * innerLen, y0 + ny * innerLen, state.glowStrokePaint)
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, lum * 0.4f), alpha)
      canvas.drawLine(x0, y0, x0 + nx * innerLen, y0 + ny * innerLen, state.strokePaint)

      // Mirrored echo tip floating inward
      if (len > innerLen + gap + 1.5f) {
        state.strokePaint.color = applyAlpha(lerpArgb(cS, cG, 0.45f + lum * 0.4f), (alpha * (0.64f + lum * 0.28f)).coerceIn(0f, 1f))
        canvas.drawLine(
          x0 + nx * (innerLen + gap),
          y0 + ny * (innerLen + gap),
          x0 + nx * len,
          y0 + ny * len,
          state.strokePaint,
        )
      }
    }
  }

  // 5. FREQUENCY LINE (REVAMPED): continuous horizontal undulation, traveling phase, luminous trail & glow beads
  private fun drawFrequencyLine(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val steps = if (isPreview) 68 else 118
    val t = engine.phaseTimeSec
    val overallLum = reactiveLum(engine, lightingSettings, 0.5f)

    // Draw trailing afterglow ribbons from ring buffer (oldest -> newest)
    for (age in EffectAnimationEngine.TRAIL_LAYERS - 1 downTo 1) {
      val histIdx = (engine.waveTrailHead - age + EffectAnimationEngine.TRAIL_LAYERS) % EffectAnimationEngine.TRAIL_LAYERS
      val hist = engine.waveTrailHistory[histIdx]
      val ageFade = (1f - age.toFloat() / EffectAnimationEngine.TRAIL_LAYERS)
      state.workPath.reset()
      for (i in 0..steps) {
        val frac = (i % steps).toFloat() / steps
        val d = frac * pathLen
        sampleInwardNormal(state, d)
        val nx = state.normalX
        val ny = state.normalY
        val hIdx = ((frac * EffectAnimationEngine.TRAIL_SAMPLES).toInt()).coerceIn(0, EffectAnimationEngine.TRAIL_SAMPLES - 1)
        val undulate = sin((frac * 16.0 - t * 3.8 + age * 0.45).toDouble()).toFloat() * 0.5f + 0.5f
        val depth = g.clampDepth((hist[hIdx] * (0.55f + undulate * 0.45f) + engine.smMelody * 0.16f + overallLum * 0.10f) * (0.65f + ageFade * 0.25f))
        val px = state.pos[0] + nx * depth
        val py = state.pos[1] + ny * depth
        if (i == 0) state.workPath.moveTo(px, py) else state.workPath.lineTo(px, py)
      }
      state.workPath.close()
      state.strokePaint.strokeWidth = g.lineStrokePx * (0.55f + ageFade * 0.45f)
      state.strokePaint.color = applyAlpha(lerpArgb(cS, cA, ageFade), (alpha * ageFade * (0.38f + overallLum * 0.34f) * glowScale).coerceIn(0f, 0.85f))
      canvas.drawPath(state.workPath, state.strokePaint)
    }

    // Active crisp traveling wave line + horizontal energy surge beads
    state.workPath.reset()
    val beadInterval = steps / (if (isPreview) 6 else 10)
    for (i in 0..steps) {
      val frac = (i % steps).toFloat() / steps
      val d = frac * pathLen
      sampleInwardNormal(state, d)
      val nx = state.normalX
      val ny = state.normalY
      val e = bandOrFeatureEnergy(engine, (frac * 24).toInt(), frac * 12f)
      val travelingWave =
        sin((frac * 22.0 - t * 5.2).toDouble()).toFloat() * 0.45f +
          cos((frac * 36.0 + t * 3.4).toDouble()).toFloat() * 0.28f +
          sin((frac * 8.0 - t * 2.1).toDouble()).toFloat() * 0.27f
      val mod = (travelingWave * 0.5f + 0.5f)
      val vocalLift = engine.smVocals * 0.34f * (0.5f + 0.5f * sin(frac * 14f + t * 4f))
      val depth = g.clampDepth((e * 0.62f + vocalLift + engine.smMelody * 0.22f + overallLum * 0.14f) * (0.38f + mod * 0.62f))
      val px = state.pos[0] + nx * depth
      val py = state.pos[1] + ny * depth
      if (i == 0) state.workPath.moveTo(px, py) else state.workPath.lineTo(px, py)

      if (i < steps && i % beadInterval == 0 && (e > 0.2f || overallLum > 0.18f)) {
        state.fillPaint.color = applyAlpha(cG, (alpha * (0.28f + overallLum * 0.35f) * glowScale).coerceIn(0f, 0.8f))
        canvas.drawCircle(px, py, g.lineStrokePx * (2.1f + overallLum * 0.8f), state.fillPaint)
        state.fillPaint.color = applyAlpha(cA, alpha * 0.92f)
        canvas.drawCircle(px, py, g.lineStrokePx * 1.0f, state.fillPaint)
      }
    }
    state.workPath.close()

    state.glowStrokePaint.strokeWidth = g.lineStrokePx * (3.2f + overallLum * 1.1f)
    state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.24f + overallLum * 0.38f) * glowScale).coerceIn(0f, 0.82f))
    canvas.drawPath(state.workPath, state.glowStrokePaint)

    state.strokePaint.strokeWidth = g.lineStrokePx * 1.35f
    state.strokePaint.color = applyAlpha(lerpArgb(cP, cA, 0.55f), alpha)
    canvas.drawPath(state.workPath, state.strokePaint)
  }

  // 6. PULSE RINGS (RESTORED): concentric reactive pulse rings expanding from corners & system frame
  private fun drawPulseRings(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val l = g.insetLeftPx
    val t = g.insetTopPx
    val r = g.widthPx - g.insetRightPx
    val b = g.heightPx - g.insetBottomPx
    val minDim = minOf((r - l).coerceAtLeast(10f), (b - t).coerceAtLeast(10f))
    val maxR = minDim * (if (isPreview) 0.42f else 0.24f)
    val ringCount = if (isPreview) 3 else 4
    val basePhase = (engine.phaseTimeSec * 0.65f + engine.smTempoPhase * 0.35f) % 1f
    val bassLum = reactiveLum(engine, lightingSettings, 0.12f)
    val highLum = reactiveLum(engine, lightingSettings, 0.88f)

    for (ring in 0 until ringCount) {
      val phase = (basePhase + ring.toFloat() / ringCount) % 1f
      val radius = (maxR * (0.18f + phase * 0.86f) * (0.85f + engine.smBass * 0.22f + engine.smImpact * 0.18f)).coerceAtLeast(6f)
      val fade = (1f - phase).coerceIn(0f, 1f)
      val col = tripleLerp(cP, cS, cA, phase)
      val ringAlpha = (alpha * fade * (0.48f + bassLum * 0.35f + highLum * 0.18f)).coerceIn(0f, 0.92f)
      val strokeW = g.lineStrokePx * (0.65f + fade * 1.15f + bassLum * 0.4f)

      state.glowStrokePaint.strokeWidth = strokeW * 2.1f
      state.glowStrokePaint.color = applyAlpha(cG, (ringAlpha * 0.38f * glowScale).coerceIn(0f, 0.65f))
      state.strokePaint.strokeWidth = strokeW
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, bassLum * 0.38f), ringAlpha)

      if (isPreview) {
        val mcx = (l + r) * 0.5f
        val mcy = (t + b) * 0.5f
        canvas.drawCircle(mcx, mcy, radius, state.glowStrokePaint)
        canvas.drawCircle(mcx, mcy, radius, state.strokePaint)
      } else {
        for (c in 0..3) {
          val cx = if (c == 0 || c == 3) l else r
          val cy = if (c <= 1) t else b
          canvas.drawCircle(cx, cy, radius, state.glowStrokePaint)
          canvas.drawCircle(cx, cy, radius, state.strokePaint)
        }
      }
    }

    // Subtle concentric inner contour pulse wrapping the screen edge
    if (lightingSettings.decorativeElementsEnabled) {
      val pulseInset = g.bandThicknessPx * (0.20f + basePhase * 0.68f)
      g.buildContinuousPerimeterPath(state.workPath, state.rect, inset = pulseInset)
      state.strokePaint.strokeWidth = g.lineStrokePx * 0.72f
      state.strokePaint.color = applyAlpha(lerpArgb(cA, cG, highLum * 0.4f), (alpha * (1f - basePhase) * (0.36f + bassLum * 0.36f)).coerceIn(0f, 0.8f))
      canvas.drawPath(state.workPath, state.strokePaint)
    }
  }

  // 6. AURORA FLOW (NEW — replaces Pulse Rings): organic flowing aurora ribbons around corners & system bars
  private fun drawAuroraFlow(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val steps = if (isPreview) 60 else 104
    val t = engine.phaseTimeSec
    val layers = if (lightingSettings.reflectionsEnabled) 3 else 2
    val lightingOn = lightingSettings.reactiveLightingEnabled

    for (layer in 0 until layers) {
      val layerColor =
        when (layer) {
          0 -> cP
          1 -> cS
          else -> cA
        }
      // Differentiated band response per aurora ribbon (bass / mid / high blended smoothly)
      val bandLum =
        if (lightingOn) {
          when (layer) {
            0 -> engine.lighting.bassGlow * 0.72f + engine.lighting.combinedGlow * 0.28f
            1 -> engine.lighting.midGlow * 0.72f + engine.lighting.combinedGlow * 0.28f
            else -> engine.lighting.highGlow * 0.72f + engine.lighting.combinedGlow * 0.28f
          }
        } else {
          0f
        }
      val spd = 1.6f + layer * 0.7f
      val offset = layer * 2.05f
      val depthFactor = 1.0f - layer * 0.20f

      state.workPath.reset()
      for (i in 0..steps) {
        val frac = (i % steps).toFloat() / steps
        val d = frac * pathLen
        sampleInwardNormal(state, d)
        val nx = state.normalX
        val ny = state.normalY
        val curtain =
          (sin((frac * 10.0 + t * spd + offset).toDouble()).toFloat() * 0.5f + 0.5f) * 0.65f +
            (cos((frac * 18.0 - t * spd * 0.6 + offset).toDouble()).toFloat() * 0.5f + 0.5f) * 0.35f
        val response =
          (engine.smEnergy * 0.40f + engine.smVocals * 0.38f + engine.smMelody * 0.32f + engine.smTransition * 0.28f + engine.smBass * 0.22f)
            .coerceIn(0f, 1f)
        val depth = g.clampDepth((0.18f + response * 0.82f) * curtain * depthFactor)
        val px = state.pos[0] + nx * depth
        val py = state.pos[1] + ny * depth
        if (i == 0) state.workPath.moveTo(px, py) else state.workPath.lineTo(px, py)
      }
      state.workPath.close()

      // Soft wide aurora glow stroke driven by reactive band luminance
      val glowAlpha =
        if (lightingOn) {
          (alpha * (0.10f + bandLum * 0.42f * glowScale) * (1f - layer * 0.16f)).coerceIn(0f, 0.72f)
        } else {
          alpha * 0.08f
        }
      state.glowStrokePaint.strokeWidth = g.bandThicknessPx * (0.52f + bandLum * 0.22f - layer * 0.10f).coerceAtLeast(0.16f)
      state.glowStrokePaint.color = applyAlpha(lerpArgb(layerColor, cG, 0.35f + bandLum * 0.35f), glowAlpha)
      canvas.drawPath(state.workPath, state.glowStrokePaint)

      state.strokePaint.strokeWidth = g.lineStrokePx * (1.25f - layer * 0.25f)
      state.strokePaint.color =
        applyAlpha(lerpArgb(layerColor, cG, bandLum * 0.45f), (alpha * (0.58f + bandLum * 0.38f - layer * 0.12f)).coerceIn(0f, 1f))
      canvas.drawPath(state.workPath, state.strokePaint)
    }

    // Optional delicate particle shimmer along peak aurora crest
    if (lightingSettings.particlesEnabled && lightingOn && engine.lighting.highGlow > 0.25f) {
      val sparks = if (isPreview) 6 else 12
      val sparkAlpha = (alpha * engine.lighting.highGlow * 0.75f).coerceIn(0f, 0.8f)
      state.fillPaint.color = applyAlpha(cG, sparkAlpha)
      for (s in 0 until sparks) {
        val frac = ((s.toFloat() / sparks) + t * 0.06f) % 1f
        sampleInwardNormal(state, frac * pathLen)
        val nx = state.normalX
        val ny = state.normalY
        val dist = g.bandThicknessPx * (0.25f + 0.55f * (0.5f + 0.5f * sin(t * 2.5f + s * 1.9f)))
        canvas.drawCircle(state.pos[0] + nx * dist, state.pos[1] + ny * dist, g.lineStrokePx * 0.85f, state.fillPaint)
      }
    }
  }

  // 7. RADIAL SPECTRUM — angled luminous sunburst rays fanning smoothly around all edges & corners
  private fun drawRadialSpectrum(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val rays = if (isPreview) 36 else 64
    val step = pathLen / rays
    val t = engine.phaseTimeSec
    state.strokePaint.strokeWidth = g.lineStrokePx * 0.95f
    state.glowStrokePaint.strokeWidth = g.lineStrokePx * 2.2f

    for (i in 0 until rays) {
      val d = i * step
      val bandPos = i.toFloat() / rays
      sampleInwardNormal(state, d)
      val nx = state.normalX
      val ny = state.normalY
      val tx = state.tan[0]
      val ty = state.tan[1]
      val e = bandOrFeatureEnergy(engine, i, i * 0.3f)
      val lum = reactiveLum(engine, lightingSettings, bandPos)
      val len = g.clampDepth((e * 0.86f + lum * 0.22f).coerceIn(0f, 1f))
      val slant = sin((bandPos * 4f * PI + t * 1.4f)).toFloat() * len * 0.58f
      val x0 = state.pos[0]
      val y0 = state.pos[1]
      val x1 = x0 + nx * len + tx * slant
      val y1 = y0 + ny * len + ty * slant
      val col = tripleLerp(cP, cA, cS, bandPos)

      state.glowStrokePaint.color = applyAlpha(cG, (alpha * (0.16f + lum * 0.36f) * glowScale).coerceIn(0f, 0.78f))
      canvas.drawLine(x0, y0, x1, y1, state.glowStrokePaint)
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, lum * 0.42f), (alpha * (0.50f + e * 0.35f + lum * 0.22f)).coerceIn(0f, 1f))
      canvas.drawLine(x0, y0, x1, y1, state.strokePaint)
    }
  }

  // 8. AUDIO DOTS — luminous glowing node matrix layered inside the perimeter depth
  private fun drawAudioDots(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val cols = if (isPreview) 28 else 52
    val rows = 3
    val step = pathLen / cols
    val rowSpacing = (g.bandThicknessPx / (rows + 0.4f)).coerceAtLeast(3f)
    val baseR = (rowSpacing * 0.34f).coerceIn(1.5f, 4.8f)

    for (i in 0 until cols) {
      val d = i * step + step * 0.5f
      val bandPos = i.toFloat() / cols
      sampleInwardNormal(state, d)
      val nx = state.normalX
      val ny = state.normalY
      val x0 = state.pos[0]
      val y0 = state.pos[1]
      val e = bandOrFeatureEnergy(engine, i, i * 0.5f)
      val lum = reactiveLum(engine, lightingSettings, bandPos)
      val lit = ((e * 0.85f + lum * 0.30f) * rows).roundToInt().coerceIn(0, rows)
      val col = tripleLerp(cP, cS, cA, bandPos)

      for (r in 0 until rows) {
        val dist = rowSpacing * (r + 0.65f)
        val cx = x0 + nx * dist
        val cy = y0 + ny * dist
        if (r < lit) {
          val frac = r.toFloat() / (rows - 1).coerceAtLeast(1)
          state.fillPaint.color = applyAlpha(cG, (alpha * (0.20f + lum * 0.42f) * glowScale).coerceIn(0f, 0.82f))
          canvas.drawCircle(cx, cy, baseR * (1.7f + lum * 0.7f), state.fillPaint)
          state.fillPaint.color = applyAlpha(lerpArgb(col, cG, (frac * 0.42f + lum * 0.42f).coerceIn(0f, 1f)), alpha)
          canvas.drawCircle(cx, cy, baseR * (0.85f + e * 0.25f + lum * 0.20f), state.fillPaint)
        } else {
          state.fillPaint.color = applyAlpha(col, alpha * 0.14f)
          canvas.drawCircle(cx, cy, baseR * 0.52f, state.fillPaint)
        }
      }
    }
  }

  // 9. FLOW WAVE — silk layered harmonic veils curving continuously along edges
  private fun drawFlowWave(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry, pathLen: Float,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
  ) {
    val steps = if (isPreview) 60 else 108
    val t = engine.phaseTimeSec
    for (layer in 0..1) {
      val lum = reactiveLum(engine, lightingSettings, if (layer == 0) 0.2f else 0.8f)
      val speed = if (layer == 0) 2.5f else 3.7f
      val offset = layer * 1.8f
      val scale = if (layer == 0) 0.94f else 0.62f

      state.workPath.reset()
      for (i in 0..steps) {
        val frac = (i % steps).toFloat() / steps
        val d = frac * pathLen
        sampleInwardNormal(state, d)
        val nx = state.normalX
        val ny = state.normalY
        val wave = sin((frac * 12.0 + t * speed + offset).toDouble()).toFloat() * 0.5f + 0.5f
        val energyDrive = (engine.smEnergy * 0.42f + engine.smBass * 0.24f + engine.smVocals * 0.28f + engine.smMelody * 0.20f + lum * 0.22f)
        val depth = g.clampDepth((0.16f + energyDrive * 0.84f) * wave * scale)
        val px = state.pos[0] + nx * depth
        val py = state.pos[1] + ny * depth
        if (i == 0) state.workPath.moveTo(px, py) else state.workPath.lineTo(px, py)
      }
      state.workPath.close()

      val col = if (layer == 0) cP else cA
      state.glowStrokePaint.strokeWidth = g.bandThicknessPx * (if (layer == 0) 0.44f else 0.28f) * (0.85f + lum * 0.35f)
      state.glowStrokePaint.color = applyAlpha(lerpArgb(col, cG, 0.35f + lum * 0.3f), (alpha * (0.18f + lum * 0.36f) * glowScale).coerceIn(0f, 0.78f))
      canvas.drawPath(state.workPath, state.glowStrokePaint)

      state.strokePaint.strokeWidth = g.lineStrokePx * (if (layer == 0) 1.3f else 0.9f)
      state.strokePaint.color = applyAlpha(lerpArgb(col, cG, lum * 0.35f), alpha * (if (layer == 0) 0.86f else 0.66f))
      canvas.drawPath(state.workPath, state.strokePaint)
    }
  }

  // 10. 3D EQUALIZER (REACTIVE VOLUMETRIC PILLARS): perspective 3D columns with dynamic
  // audio-correlated pillar redistribution (GRAVES, MEDIOS, AGUDOS + intermediate/extra pillars)
  // and independent 0%-100% vertical animation intensity control.
  private fun drawEqualizer3D(
    canvas: Canvas, state: EffectRenderState, engine: EffectAnimationEngine,
    g: ScreenShapeGeometry,
    cP: Int, cS: Int, cA: Int, cG: Int, alpha: Float, glowScale: Float, isPreview: Boolean,
    lightingSettings: MusicVisualizationSettings,
    verticalAnimationIntensity: Float = 1.0f,
  ) {
    val l = g.insetLeftPx + g.topLeftRadiusPx * 0.42f
    val r = g.widthPx - g.insetRightPx - g.topRightRadiusPx * 0.42f
    val t = g.insetTopPx + g.topLeftRadiusPx * 0.42f
    val b = g.heightPx - g.insetBottomPx - g.bottomLeftRadiusPx * 0.42f
    val cx = (l + r) * 0.5f
    val cy = (t + b) * 0.5f
    val minDim = minOf(g.widthPx, g.heightPx).coerceAtLeast(1f)
    val depthScale = (g.bandThicknessPx / (minDim * 0.065f)).coerceIn(0.6f, 1.4f)
    val lightingOn = lightingSettings.reactiveLightingEnabled
    // Strictly guard 0%..100% vertical intensity against NaN/Inf; at 0% pillars keep resting 3D shape
    // while analysis, reactive lighting, color sync, and dynamic band shifts continue normally.
    val vertScale =
      verticalAnimationIntensity
        .let { if (it.isFinite()) it else 1.0f }
        .coerceIn(0f, 1f)

    val hCount = if (isPreview) 10 else 16
    val hSpan = (r - l).coerceAtLeast(10f)
    val hStep = hSpan / hCount
    val bw = hStep * 0.62f

    // Bottom & Top perspective 3D pillars receding toward center vanishing point (cx, cy)
    for (i in 0 until hCount) {
      val catPosB = engine.dynamicPillarBandCategoryPos(i, hCount, edgeSeed = 0)
      val catPosT = engine.dynamicPillarBandCategoryPos(i, hCount, edgeSeed = 1)
      val eB = engine.pillarEnergyForMode(i, hCount, edgeSeed = 0)
      val eT = engine.pillarEnergyForMode(i, hCount, edgeSeed = 1)
      val lumB = if (lightingOn) engine.lighting.luminanceForBandPosition(catPosB) else 0f
      val lumT = if (lightingOn) engine.lighting.luminanceForBandPosition(catPosT) else 0f

      val baseX0 = l + i * hStep + (hStep - bw) * 0.5f
      val baseX1 = baseX0 + bw
      val colB = tripleLerp(cP, cS, cA, catPosB)
      val colT = tripleLerp(cA, cS, cP, catPosT)
      val depthB = (0.06f + eB * 0.22f * vertScale) * depthScale
      val depthT = (0.055f + eT * 0.19f * vertScale) * depthScale

      draw3DColumn(
        canvas, state,
        x0 = baseX0, y0 = g.heightPx - g.insetBottomPx,
        x1 = baseX1, y1 = g.heightPx - g.insetBottomPx,
        vanishX = cx, vanishY = cy,
        depthRatio = if (depthB.isFinite()) depthB else 0.06f,
        color = colB, glowColor = cG, alpha = alpha, glowScale = glowScale,
        pillarLuminance = lumB,
        showReflection = lightingSettings.reflectionsEnabled,
        showParticles = lightingSettings.particlesEnabled,
        isPreview = isPreview,
      )

      draw3DColumn(
        canvas, state,
        x0 = baseX0, y0 = g.insetTopPx,
        x1 = baseX1, y1 = g.insetTopPx,
        vanishX = cx, vanishY = cy,
        depthRatio = if (depthT.isFinite()) depthT else 0.055f,
        color = colT, glowColor = cG, alpha = alpha * 0.94f, glowScale = glowScale,
        pillarLuminance = lumT,
        showReflection = lightingSettings.reflectionsEnabled,
        showParticles = lightingSettings.particlesEnabled,
        isPreview = isPreview,
      )
    }

    // Left & Right perspective 3D pillars (including intermediate/additional pillars)
    val vCount = if (isPreview) 6 else 14
    val vSpan = (b - t).coerceAtLeast(10f)
    val vStep = vSpan / vCount
    val bh = vStep * 0.60f
    for (i in 0 until vCount) {
      val catPosL = engine.dynamicPillarBandCategoryPos(i, vCount, edgeSeed = 2)
      val catPosR = engine.dynamicPillarBandCategoryPos(i, vCount, edgeSeed = 3)
      val eL = engine.pillarEnergyForMode(i, vCount, edgeSeed = 2)
      val eR = engine.pillarEnergyForMode(i, vCount, edgeSeed = 3)
      val lumL = if (lightingOn) engine.lighting.luminanceForBandPosition(catPosL) else 0f
      val lumR = if (lightingOn) engine.lighting.luminanceForBandPosition(catPosR) else 0f

      val baseY0 = t + i * vStep + (vStep - bh) * 0.5f
      val baseY1 = baseY0 + bh
      val colL = lerpArgb(cP, cS, catPosL)
      val colR = lerpArgb(cS, cA, catPosR)
      val depthL = (0.055f + eL * 0.19f * vertScale) * depthScale
      val depthR = (0.055f + eR * 0.19f * vertScale) * depthScale

      draw3DColumn(
        canvas, state,
        x0 = g.insetLeftPx, y0 = baseY0,
        x1 = g.insetLeftPx, y1 = baseY1,
        vanishX = cx, vanishY = cy,
        depthRatio = if (depthL.isFinite()) depthL else 0.055f,
        color = colL, glowColor = cG, alpha = alpha * 0.92f, glowScale = glowScale,
        pillarLuminance = lumL,
        showReflection = lightingSettings.reflectionsEnabled,
        showParticles = lightingSettings.particlesEnabled,
        isPreview = isPreview,
      )
      draw3DColumn(
        canvas, state,
        x0 = g.widthPx - g.insetRightPx, y0 = baseY0,
        x1 = g.widthPx - g.insetRightPx, y1 = baseY1,
        vanishX = cx, vanishY = cy,
        depthRatio = if (depthR.isFinite()) depthR else 0.055f,
        color = colR, glowColor = cG, alpha = alpha * 0.92f, glowScale = glowScale,
        pillarLuminance = lumR,
        showReflection = lightingSettings.reflectionsEnabled,
        showParticles = lightingSettings.particlesEnabled,
        isPreview = isPreview,
      )
    }
  }

  /**
   * Projects a 3D trapezoid prism receding from base edge ([x0],[y0])->([x1],[y1]) toward
   * perspective vanishing point ([vanishX],[vanishY]).
   * Reactive pillar illumination strictly follows [pillarLuminance] (0 when silent/paused/off).
   */
  private fun draw3DColumn(
    canvas: Canvas, state: EffectRenderState,
    x0: Float, y0: Float, x1: Float, y1: Float,
    vanishX: Float, vanishY: Float,
    depthRatio: Float,
    color: Int, glowColor: Int, alpha: Float, glowScale: Float,
    pillarLuminance: Float = 0f,
    showReflection: Boolean = true,
    showParticles: Boolean = false,
    isPreview: Boolean = false,
  ) {
    val d = depthRatio.coerceIn(0.02f, 0.25f)
    val lum = pillarLuminance.coerceIn(0f, 1f)
    val tx0 = x0 + (vanishX - x0) * d
    val ty0 = y0 + (vanishY - y0) * d
    val tx1 = x1 + (vanishX - x1) * d
    val ty1 = y1 + (vanishY - y1) * d

    // Build volumetric pillar face
    state.workPath.reset()
    state.workPath.moveTo(x0, y0)
    state.workPath.lineTo(x1, y1)
    state.workPath.lineTo(tx1, ty1)
    state.workPath.lineTo(tx0, ty0)
    state.workPath.close()

    // 0. Optional soft pillar aura/reflection behind column when reactive lighting is active
    if (showReflection && lum > 0.03f) {
      state.glowStrokePaint.strokeWidth = (if (isPreview) 6f else 11f) * (0.65f + lum * 0.65f)
      state.glowStrokePaint.color = applyAlpha(lerpArgb(color, glowColor, 0.45f), (alpha * lum * 0.34f * glowScale).coerceIn(0f, 0.56f))
      canvas.drawPath(state.workPath, state.glowStrokePaint)
    }

    // 1. Main body face — dark shaded at rest, illuminated vibrantly with audio energy
    val bodyTint =
      if (lum > 0.01f) lerpArgb(lerpArgb(color, Color.BLACK, 0.34f), lerpArgb(color, glowColor, 0.52f), lum * 0.85f)
      else lerpArgb(color, Color.BLACK, 0.46f)
    val bodyAlpha = (alpha * (0.62f + lum * 0.34f)).coerceIn(0f, 0.96f)
    state.fillPaint.color = applyAlpha(bodyTint, bodyAlpha)
    canvas.drawPath(state.workPath, state.fillPaint)

    // 2. Crisp extruded side edges giving unmistakable 3D depth
    val edgeColor = lerpArgb(color, glowColor, 0.25f + lum * 0.60f)
    state.strokePaint.strokeWidth = 1.4f + lum * 1.1f
    state.strokePaint.color = applyAlpha(edgeColor, (alpha * (0.38f + lum * 0.58f)).coerceIn(0f, 0.98f))
    canvas.drawPath(state.workPath, state.strokePaint)

    // 3. Illuminated top cap facing the user (brightness scales smoothly with pillarLuminance)
    if (lum > 0.03f) {
      state.glowStrokePaint.strokeWidth = (if (isPreview) 4.2f else 7.2f) * (0.7f + lum * 0.6f)
      state.glowStrokePaint.color = applyAlpha(glowColor, (alpha * lum * 0.58f * glowScale).coerceIn(0f, 0.78f))
      canvas.drawLine(tx0, ty0, tx1, ty1, state.glowStrokePaint)
    }

    val capColor = lerpArgb(color, lerpArgb(glowColor, Color.WHITE, lum * 0.45f), 0.32f + lum * 0.62f)
    state.strokePaint.strokeWidth = 2.2f + lum * 1.6f
    state.strokePaint.color = applyAlpha(capColor, (alpha * (0.48f + lum * 0.52f)).coerceIn(0f, 1f))
    canvas.drawLine(tx0, ty0, tx1, ty1, state.strokePaint)

    // 4. Optional subtle luminous micro-spark floating just above high-energy pillar cap
    if (showParticles && lum > 0.48f) {
      val midCapX = (tx0 + tx1) * 0.5f
      val midCapY = (ty0 + ty1) * 0.5f
      val sparkX = midCapX + (vanishX - midCapX) * 0.045f
      val sparkY = midCapY + (vanishY - midCapY) * 0.045f
      state.fillPaint.color = applyAlpha(glowColor, (alpha * (lum - 0.35f) * 0.9f).coerceIn(0f, 0.75f))
      canvas.drawCircle(sparkX, sparkY, if (isPreview) 1.5f else 2.6f, state.fillPaint)
    }
  }

  private fun ensureGradient(
    state: EffectRenderState,
    g: ScreenShapeGeometry,
    cP: Int, cS: Int, cA: Int, cG: Int,
  ) {
    if (
      state.perimeterGradient != null &&
      state.cachedW == g.widthPx &&
      state.cachedH == g.heightPx &&
      state.cachedP == cP &&
      state.cachedS == cS &&
      state.cachedA == cA &&
      state.cachedG == cG
    ) {
      return
    }
    state.colorStops[0] = cA
    state.colorStops[1] = cS
    state.colorStops[2] = cP
    state.colorStops[3] = cG
    state.colorStops[4] = cA
    state.perimeterGradient =
      LinearGradient(
        0f, 0f, g.widthPx.coerceAtLeast(1f), g.heightPx.coerceAtLeast(1f),
        state.colorStops, null, Shader.TileMode.CLAMP,
      )
    state.cachedW = g.widthPx
    state.cachedH = g.heightPx
    state.cachedP = cP
    state.cachedS = cS
    state.cachedA = cA
    state.cachedG = cG
  }

  fun lerpArgb(a: Int, b: Int, tRaw: Float): Int {
    val t = tRaw.coerceIn(0f, 1f)
    val r = (((a ushr 16) and 0xFF) + (((b ushr 16) and 0xFF) - ((a ushr 16) and 0xFF)) * t).roundToInt().coerceIn(0, 255)
    val g = (((a ushr 8) and 0xFF) + (((b ushr 8) and 0xFF) - ((a ushr 8) and 0xFF)) * t).roundToInt().coerceIn(0, 255)
    val bl = ((a and 0xFF) + ((b and 0xFF) - (a and 0xFF)) * t).roundToInt().coerceIn(0, 255)
    return Color.rgb(r, g, bl)
  }

  private fun tripleLerp(c0: Int, c1: Int, c2: Int, tRaw: Float): Int {
    val t = tRaw.coerceIn(0f, 1f)
    return if (t < 0.5f) lerpArgb(c0, c1, t * 2f) else lerpArgb(c1, c2, (t - 0.5f) * 2f)
  }

  fun applyAlpha(argb: Int, alpha: Float): Int {
    val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
    return (a shl 24) or (argb and 0x00FFFFFF)
  }
}
