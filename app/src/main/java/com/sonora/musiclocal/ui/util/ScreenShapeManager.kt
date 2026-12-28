package com.sonora.musiclocal.ui.util

import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * Physical rounded screen contour & safe edge geometry shared by:
 * - Single continuous `WindowManager` overlay (`EffectOverlayRenderer`)
 * - In-app fullscreen visualizer (`EdgeMusicVisualizerOverlay`)
 * - Unified effect preview cards (`EffectPreviewRenderer`)
 *
 * Queries real device corner radii via Android 12+ (`API 31+`) `WindowInsets.getRoundedCorner`
 * whenever available, falling back smoothly to a sensible proportion on older OS versions.
 */
@Immutable
data class ScreenShapeGeometry(
  val widthPx: Float,
  val heightPx: Float,
  val insetLeftPx: Float,
  val insetTopPx: Float,
  val insetRightPx: Float,
  val insetBottomPx: Float,
  val topLeftRadiusPx: Float,
  val topRightRadiusPx: Float,
  val bottomRightRadiusPx: Float,
  val bottomLeftRadiusPx: Float,
  val statusBarHeightPx: Float,
  val navBarHeightPx: Float,
  val bandThicknessPx: Float,
  val glowThicknessPx: Float,
  val lineStrokePx: Float,
  val perimeterLengthPx: Float,
  val density: Float,
) {
  val isValid: Boolean
    get() = widthPx > 20f && heightPx > 20f && bandThicknessPx > 0f

  val maxCornerRadiusPx: Float
    get() = maxOf(topLeftRadiusPx, topRightRadiusPx, bottomRightRadiusPx, bottomLeftRadiusPx)

  fun clampDepth(normalizedEnergy: Float): Float {
    val e = normalizedEnergy.coerceIn(0f, 1f)
    return (lineStrokePx + (bandThicknessPx - lineStrokePx) * e)
      .coerceIn(lineStrokePx, bandThicknessPx)
  }

  /**
   * Builds a single continuous closed [Path] matching the device's outer edges and real rounded
   * corners (offset inward by [inset] pixels). Zero heap allocations!
   */
  fun buildContinuousPerimeterPath(
    outPath: Path,
    scratchRect: RectF,
    inset: Float = 0f,
  ) {
    outPath.reset()
    val l = insetLeftPx + inset
    val t = insetTopPx + inset
    val r = (widthPx - insetRightPx - inset).coerceAtLeast(l + 2f)
    val b = (heightPx - insetBottomPx - inset).coerceAtLeast(t + 2f)
    val maxR = minOf((r - l) * 0.45f, (b - t) * 0.45f).coerceAtLeast(0f)

    val tl = (topLeftRadiusPx - inset).coerceIn(0f, maxR)
    val tr = (topRightRadiusPx - inset).coerceIn(0f, maxR)
    val br = (bottomRightRadiusPx - inset).coerceIn(0f, maxR)
    val bl = (bottomLeftRadiusPx - inset).coerceIn(0f, maxR)

    val radii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
    scratchRect.set(l, t, r, b)
    outPath.addRoundRect(scratchRect, radii, Path.Direction.CW)
  }
}

object ScreenShapeManager {
  private const val MAX_CENTER_PENETRATION_RATIO = 0.082f
  private const val BAND_SCALE_RATIO = 0.062f

  /**
   * Queries real hardware corner radii & system bar insets from an attached Android [View].
   */
  fun fromView(view: View): ScreenShapeGeometry {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    val density = view.resources.displayMetrics.density.coerceAtLeast(0.75f)
    val fallbackRadius = minOf(w, h) * 0.065f

    var tlR = fallbackRadius
    var trR = fallbackRadius
    var brR = fallbackRadius
    var blR = fallbackRadius
    var statusH = 28f * density
    var navH = 24f * density

    val rootInsets: WindowInsets? = view.rootWindowInsets
    if (rootInsets != null) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val status = rootInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())
        val nav = rootInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        if (status.top > 0) statusH = status.top.toFloat()
        if (nav.bottom > 0) navH = nav.bottom.toFloat()
      } else {
        @Suppress("DEPRECATION")
        if (rootInsets.systemWindowInsetTop > 0) statusH = rootInsets.systemWindowInsetTop.toFloat()
        @Suppress("DEPRECATION")
        if (rootInsets.systemWindowInsetBottom > 0) navH = rootInsets.systemWindowInsetBottom.toFloat()
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        rootInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.let {
          tlR = if (it > 0) it.toFloat() else fallbackRadius * 0.45f
        }
        rootInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius?.let {
          trR = if (it > 0) it.toFloat() else fallbackRadius * 0.45f
        }
        rootInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius?.let {
          brR = if (it > 0) it.toFloat() else fallbackRadius * 0.45f
        }
        rootInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.let {
          blR = if (it > 0) it.toFloat() else fallbackRadius * 0.45f
        }
      }
    }

    return compute(
      widthPx = w,
      heightPx = h,
      density = density,
      topLeftRadiusPx = tlR,
      topRightRadiusPx = trR,
      bottomRightRadiusPx = brR,
      bottomLeftRadiusPx = blR,
      statusBarHeightPx = statusH,
      navBarHeightPx = navH,
    )
  }

  /**
   * Pure deterministic geometry calculator usable in Compose, Overlay Views, Previews, and JVM tests.
   */
  fun compute(
    widthPx: Float,
    heightPx: Float,
    density: Float,
    topLeftRadiusPx: Float = minOf(widthPx, heightPx) * 0.068f,
    topRightRadiusPx: Float = minOf(widthPx, heightPx) * 0.068f,
    bottomRightRadiusPx: Float = minOf(widthPx, heightPx) * 0.068f,
    bottomLeftRadiusPx: Float = minOf(widthPx, heightPx) * 0.068f,
    statusBarHeightPx: Float = 28f * density.coerceAtLeast(0.75f),
    navBarHeightPx: Float = 20f * density.coerceAtLeast(0.75f),
    insetLeftPx: Float = 0f,
    insetTopPx: Float = 0f,
    insetRightPx: Float = 0f,
    insetBottomPx: Float = 0f,
    isPreview: Boolean = false,
  ): ScreenShapeGeometry {
    val pxPerDp = density.coerceAtLeast(0.75f)
    val safeW = (widthPx - insetLeftPx - insetRightPx).coerceAtLeast(0f)
    val safeH = (heightPx - insetTopPx - insetBottomPx).coerceAtLeast(0f)
    val minDim = minOf(safeW, safeH)

    val maxBandPx =
      if (isPreview) {
        (minDim * 0.145f).coerceIn(8f, 26f)
      } else {
        minOf(
          (minDim * BAND_SCALE_RATIO).coerceIn(14f * pxPerDp, 34f * pxPerDp),
          minDim * MAX_CENTER_PENETRATION_RATIO,
        )
      }.coerceAtLeast(1f)

    val glowPx =
      if (isPreview) {
        (maxBandPx * 1.45f).coerceAtLeast(4f)
      } else {
        minOf(maxBandPx * 1.45f, minDim * 0.105f)
      }

    val lineStrokePx =
      if (isPreview) {
        (minDim * 0.022f).coerceIn(1.5f, 3.6f)
      } else {
        (minDim * 0.008f).coerceIn(2.0f * pxPerDp, 4.4f * pxPerDp)
      }

    val maxAllowedR = (minDim * 0.42f).coerceAtLeast(0f)
    val tl = topLeftRadiusPx.coerceIn(0f, maxAllowedR)
    val tr = topRightRadiusPx.coerceIn(0f, maxAllowedR)
    val br = bottomRightRadiusPx.coerceIn(0f, maxAllowedR)
    val bl = bottomLeftRadiusPx.coerceIn(0f, maxAllowedR)

    val straightW = maxOf(0f, safeW - tl - tr) + maxOf(0f, safeW - bl - br)
    val straightH = maxOf(0f, safeH - tl - bl) + maxOf(0f, safeH - tr - br)
    val arcTotal = ((tl + tr + br + bl) * Math.PI * 0.5).toFloat()
    val perim = (straightW + straightH + arcTotal).coerceAtLeast(1f)

    return ScreenShapeGeometry(
      widthPx = widthPx,
      heightPx = heightPx,
      insetLeftPx = insetLeftPx,
      insetTopPx = insetTopPx,
      insetRightPx = insetRightPx,
      insetBottomPx = insetBottomPx,
      topLeftRadiusPx = tl,
      topRightRadiusPx = tr,
      bottomRightRadiusPx = br,
      bottomLeftRadiusPx = bl,
      statusBarHeightPx = statusBarHeightPx.coerceIn(0f, safeH * 0.15f),
      navBarHeightPx = navBarHeightPx.coerceIn(0f, safeH * 0.15f),
      bandThicknessPx = maxBandPx,
      glowThicknessPx = glowPx,
      lineStrokePx = lineStrokePx,
      perimeterLengthPx = perim,
      density = pxPerDp,
    )
  }

  /**
   * Computes a reasonable bar/segment count along horizontal and vertical spans so density stays
   * crisp across phones, foldables, tablets, and previews.
   */
  fun horizontalNodeCount(geometry: ScreenShapeGeometry, isPreview: Boolean = false): Int =
    if (isPreview) 18 else (geometry.widthPx / (22f * geometry.density)).roundToInt().coerceIn(10, 30)

  fun verticalNodeCount(geometry: ScreenShapeGeometry, isPreview: Boolean = false): Int =
    if (isPreview) 12 else (geometry.heightPx / (22f * geometry.density)).roundToInt().coerceIn(10, 36)

  fun hasSystemRoundedCornersApi(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

  @Suppress("unused")
  fun defaultStatusBarHintDp(context: Context): Int = 28
}
