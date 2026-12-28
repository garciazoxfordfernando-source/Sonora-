package com.sonora.musiclocal.player.video

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.ui.graphics.Color
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.ui.util.CoverPaletteExtractor
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure math & adaptive throttling helper for Video Color Sync.
 * Guarantees:
 * - Zero random jumps or strobe flicker on fast scene cuts.
 * - Independent from Audio Reactive Lighting (modulates colors only, never audio intensity).
 * - Automatically reduces sampling rate when analysis is slow on constrained devices.
 */
object VideoColorSyncMath {
  const val SAMPLE_WIDTH = 28
  const val SAMPLE_HEIGHT = 28
  const val MIN_SAMPLE_INTERVAL_MS = 160L
  const val MAX_SAMPLE_INTERVAL_MS = 1_400L

  /**
   * Computes adaptive sampling interval (ms) from user update speed setting and recent extraction
   * cost so audio & rendering FPS are never sacrificed on lower-end devices.
   */
  fun computeSampleIntervalMs(
    colorUpdateSpeed: Float,
    lastExtractionDurationMs: Long,
    isLowMemory: Boolean = false,
  ): Long {
    val speed = colorUpdateSpeed.coerceIn(
      MusicVisualizationSettings.MIN_COLOR_SPEED,
      MusicVisualizationSettings.MAX_COLOR_SPEED,
    )
    // speed 1.0 -> ~200ms, speed 0.2 -> ~920ms
    var baseMs = (920f - (speed - 0.2f) * 900f).roundToInt().toLong()
    if (lastExtractionDurationMs > 18L) {
      // Back off proportionally when frame extraction gets heavy
      baseMs = (baseMs + (lastExtractionDurationMs - 14L) * 18L)
    }
    if (isLowMemory) {
      baseMs = (baseMs * 1.45f).roundToInt().toLong()
    }
    return baseMs.coerceIn(MIN_SAMPLE_INTERVAL_MS, MAX_SAMPLE_INTERVAL_MS)
  }

  /**
   * Computes per-frame interpolation alpha from transition smoothness and elapsed delta time.
   */
  fun computeTransitionAlpha(dtSec: Float, transitionSmoothness: Float): Float {
    val smooth = transitionSmoothness.coerceIn(
      MusicVisualizationSettings.MIN_COLOR_SMOOTHNESS,
      MusicVisualizationSettings.MAX_COLOR_SMOOTHNESS,
    )
    // Higher smoothness -> softer, slower glide (avoids sudden jumps on scene cuts)
    val rate = (6.5f - smooth * 4.8f).coerceIn(1.2f, 6.2f)
    return (dtSec.coerceIn(0.004f, 0.1f) * rate).coerceIn(0.02f, 0.42f)
  }

  /**
   * Blends [originalPalette] toward [videoPalette] by [adaptationIntensity] (0 = original colors,
   * 1 = full video palette).
   */
  fun blendPalette(
    originalPalette: EdgeVisualPalette,
    videoPalette: EdgeVisualPalette,
    adaptationIntensity: Float,
  ): EdgeVisualPalette {
    val t = adaptationIntensity.coerceIn(0f, 1f)
    if (t <= 0.005f) return originalPalette
    if (t >= 0.995f) return videoPalette
    return EdgeVisualPalette(
      primary = lerpColor(originalPalette.primary, videoPalette.primary, t),
      secondary = lerpColor(originalPalette.secondary, videoPalette.secondary, t),
      accent = lerpColor(originalPalette.accent, videoPalette.accent, t),
      glow = lerpColor(originalPalette.glow, videoPalette.glow, t),
    )
  }

  fun lerpColor(a: Color, b: Color, tRaw: Float): Color {
    val t = tRaw.coerceIn(0f, 1f)
    return Color(
      red = (a.red + (b.red - a.red) * t).coerceIn(0f, 1f),
      green = (a.green + (b.green - a.green) * t).coerceIn(0f, 1f),
      blue = (a.blue + (b.blue - a.blue) * t).coerceIn(0f, 1f),
      alpha = 1f,
    )
  }
}

/**
 * Lightweight reusable downscaled frame color sampler backed by [CoverPaletteExtractor].
 * - Zero frame capture or pixel work when Video Color Sync is disabled.
 * - Reuses a single tiny `28x28` [Bitmap] and [IntArray] to avoid GC churn.
 */
class VideoFrameColorSampler {
  private var reusableBitmap: Bitmap? = null
  private val reusablePixels = IntArray(VideoColorSyncMath.SAMPLE_WIDTH * VideoColorSyncMath.SAMPLE_HEIGHT)

  var lastExtractionDurationMs: Long = 0L
    private set

  suspend fun samplePalette(textureView: TextureView): EdgeVisualPalette? {
    if (!textureView.isAvailable || textureView.width <= 0 || textureView.height <= 0) {
      return null
    }
    val startNs = System.nanoTime()
    val bitmap = ensureBitmap() ?: return null
    val captured =
      runCatching {
        textureView.getBitmap(bitmap)
      }.getOrNull() ?: return null

    captured.getPixels(
      reusablePixels,
      0,
      VideoColorSyncMath.SAMPLE_WIDTH,
      0,
      0,
      VideoColorSyncMath.SAMPLE_WIDTH,
      VideoColorSyncMath.SAMPLE_HEIGHT,
    )

    val palette =
      withContext(Dispatchers.Default) {
        CoverPaletteExtractor.extractPaletteFromArgbPixels(reusablePixels)
      }
    lastExtractionDurationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
    return palette
  }

  private fun ensureBitmap(): Bitmap? {
    val existing = reusableBitmap
    if (existing != null && !existing.isRecycled) return existing
    return runCatching {
      Bitmap.createBitmap(
        VideoColorSyncMath.SAMPLE_WIDTH,
        VideoColorSyncMath.SAMPLE_HEIGHT,
        Bitmap.Config.ARGB_8888,
      ).also { reusableBitmap = it }
    }.getOrNull()
  }

  fun release() {
    reusableBitmap?.takeIf { !it.isRecycled }?.recycle()
    reusableBitmap = null
  }
}
