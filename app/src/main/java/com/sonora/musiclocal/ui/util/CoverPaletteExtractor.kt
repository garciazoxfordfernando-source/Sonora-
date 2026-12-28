package com.sonora.musiclocal.ui.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.sonora.musiclocal.ui.theme.AmberSecondaryDark
import com.sonora.musiclocal.ui.theme.CoralPrimaryDark
import com.sonora.musiclocal.ui.theme.DynamicCoverColor
import com.sonora.musiclocal.ui.theme.IndigoTertiaryDark
import com.sonora.musiclocal.ui.theme.SonoraDynamicColorScheme
import com.sonora.musiclocal.ui.theme.SonoraPurpleAccent
import com.sonora.musiclocal.ui.theme.SonoraPurplePrimary
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class EdgeVisualPalette(
  val primary: Color,
  val secondary: Color,
  val accent: Color,
  val glow: Color,
) {
  companion object {
    /** Fixed normal colors used when Music Sync is disabled. */
    val NormalEffect =
      EdgeVisualPalette(
        primary = SonoraPurplePrimary,
        secondary = IndigoTertiaryDark,
        accent = SonoraPurpleAccent,
        glow = Color(0xFF9F7AEA),
      )

    /** Default Sonora palette used when Music Sync is enabled but the track has no cover art. */
    val DefaultSonoraSync =
      EdgeVisualPalette(
        primary = CoralPrimaryDark,
        secondary = AmberSecondaryDark,
        accent = IndigoTertiaryDark,
        glow = SonoraPurpleAccent,
      )

    /** Luminous 3D neon palette (magenta, pink, violet, blue) for 3D Equalizer pillars. */
    val Equalizer3DNeon =
      EdgeVisualPalette(
        primary = Color(0xFFFF2DAF),   // Vibrant Magenta-Pink
        secondary = Color(0xFF7B2FFF), // Deep Electric Violet
        accent = Color(0xFF2DA8FF),    // Luminous Neon Blue
        glow = Color(0xFFFF86E5),      // Soft Rose-Magenta Bloom
      )

    fun defaultForEffect(effect: com.sonora.musiclocal.domain.model.VisualizerEffect): EdgeVisualPalette =
      if (effect == com.sonora.musiclocal.domain.model.VisualizerEffect.EQUALIZER_3D) {
        Equalizer3DNeon
      } else {
        NormalEffect
      }
  }
}

object CoverPaletteExtractor {
  private const val CACHE_SIZE = 24
  private const val SAMPLE_SIZE = 40
  private const val HUE_BUCKETS = 18 // 20° per sector for smooth hue clustering
  private const val THEME_HUE_BUCKETS = 24 // 15° per sector for faithful Material You hue capture

  private val cache = LruCache<String, EdgeVisualPalette>(CACHE_SIZE)
  private val themeColorCache = LruCache<String, DynamicCoverColor>(CACHE_SIZE)

  suspend fun extractForUri(context: Context, artworkUri: String?): EdgeVisualPalette {
    val cleanUri = artworkUri?.trim().orEmpty()
    if (cleanUri.isEmpty()) return EdgeVisualPalette.DefaultSonoraSync

    cache.get(cleanUri)?.let { return it }

    val extracted =
      withContext(Dispatchers.IO) {
        runCatching {
          val loader = Coil.imageLoader(context.applicationContext)
          val request =
            ImageRequest.Builder(context.applicationContext)
              .data(cleanUri)
              .size(SAMPLE_SIZE, SAMPLE_SIZE)
              .allowHardware(false)
              .build()
          val result = loader.execute(request)
          val bitmap =
            ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
              ?: return@runCatching EdgeVisualPalette.DefaultSonoraSync
          extractFromBitmap(bitmap)
        }.getOrElse {
          EdgeVisualPalette.DefaultSonoraSync
        }
      }

    cache.put(cleanUri, extracted)
    return extracted
  }

  fun extractFromBitmap(bitmap: Bitmap): EdgeVisualPalette {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
      return EdgeVisualPalette.DefaultSonoraSync
    }
    val scaled =
      if (bitmap.width > SAMPLE_SIZE || bitmap.height > SAMPLE_SIZE) {
        Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
      } else {
        bitmap
      }
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== bitmap) {
      scaled.recycle()
    }
    return extractPaletteFromArgbPixels(pixels)
  }

  /**
   * Extracts the dominant background & atmospheric color for Material 3 You dynamic UI theming.
   * Cached per artwork URI and runs off the main thread.
   */
  suspend fun extractDominantThemeColorForUri(
    context: Context,
    artworkUri: String?,
  ): DynamicCoverColor {
    val cleanUri = artworkUri?.trim().orEmpty()
    if (cleanUri.isEmpty()) return DynamicCoverColor.FallbackSonora

    themeColorCache.get(cleanUri)?.let { return it }

    val extracted =
      withContext(Dispatchers.IO) {
        runCatching {
          val loader = Coil.imageLoader(context.applicationContext)
          val request =
            ImageRequest.Builder(context.applicationContext)
              .data(cleanUri)
              .size(SAMPLE_SIZE, SAMPLE_SIZE)
              .allowHardware(false)
              .build()
          val result = loader.execute(request)
          val bitmap =
            ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
              ?: return@runCatching DynamicCoverColor.FallbackSonora
          extractDominantThemeColorFromBitmap(bitmap)
        }.getOrElse {
          DynamicCoverColor.FallbackSonora
        }
      }

    themeColorCache.put(cleanUri, extracted)
    return extracted
  }

  fun extractDominantThemeColorFromBitmap(bitmap: Bitmap): DynamicCoverColor {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
      return DynamicCoverColor.FallbackSonora
    }
    val scaled =
      if (bitmap.width > SAMPLE_SIZE || bitmap.height > SAMPLE_SIZE) {
        Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
      } else {
        bitmap
      }
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== bitmap) {
      scaled.recycle()
    }
    return extractDominantThemeColorFromArgbPixels(pixels, width, height)
  }

  /**
   * Prioritizes outer background pixels (~20% margin at 2.5x weight) and broad chromatic coverage
   * so Material 3 You picks the cover's true dominant background color rather than tiny focal dots.
   */
  fun extractDominantThemeColorFromArgbPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): DynamicCoverColor {
    if (pixels.isEmpty() || width <= 0 || height <= 0) return DynamicCoverColor.FallbackSonora

    val borderX = max(1, (width * 0.20f).toInt())
    val borderY = max(1, (height * 0.20f).toInt())

    val weightSum = FloatArray(THEME_HUE_BUCKETS)
    val rSum = FloatArray(THEME_HUE_BUCKETS)
    val gSum = FloatArray(THEME_HUE_BUCKETS)
    val bSum = FloatArray(THEME_HUE_BUCKETS)
    var totalChromaticWeight = 0f
    var grayWeight = 0f
    var grayR = 0f
    var grayG = 0f
    var grayB = 0f
    var validCount = 0
    val hsv = FloatArray(3)

    for (idx in pixels.indices) {
      val argb = pixels[idx]
      val a = (argb ushr 24) and 0xFF
      if (a < 128) continue

      val x = idx % width
      val y = idx / width
      val isBackgroundBorder =
        x < borderX || x >= (width - borderX) || y < borderY || y >= (height - borderY)
      val regionWeight = if (isBackgroundBorder) 2.5f else 1.0f

      val r = (argb ushr 16) and 0xFF
      val g = (argb ushr 8) and 0xFF
      val b = argb and 0xFF
      rgbToHsv(r, g, b, hsv)

      val hue = hsv[0]
      val sat = hsv[1]
      val value = hsv[2]

      if (value < 0.04f) continue
      validCount++

      val valueFactor =
        when {
          value < 0.14f -> 0.55f
          value > 0.96f -> 0.65f
          else -> 1.0f
        }

      if (sat < 0.12f) {
        val w = regionWeight * 0.45f * valueFactor
        grayWeight += w
        grayR += r * w
        grayG += g * w
        grayB += b * w
        continue
      }

      val bucket = ((hue / 360f) * THEME_HUE_BUCKETS).toInt().coerceIn(0, THEME_HUE_BUCKETS - 1)
      // Area-first weighting with moderate saturation boost so true background color wins
      val weight = regionWeight * (0.65f + sat * 0.75f) * valueFactor
      weightSum[bucket] += weight
      totalChromaticWeight += weight
      rSum[bucket] += r * weight
      gSum[bucket] += g * weight
      bSum[bucket] += b * weight
    }

    if (validCount == 0) return DynamicCoverColor.FallbackSonora

    var bestBucket = -1
    var bestWeight = 0f
    for (b in 0 until THEME_HUE_BUCKETS) {
      if (weightSum[b] > bestWeight) {
        bestWeight = weightSum[b]
        bestBucket = b
      }
    }

    // Monochrome / neutral grayscale artwork
    if (bestBucket < 0 || totalChromaticWeight < (totalChromaticWeight + grayWeight) * 0.12f) {
      if (grayWeight <= 0.001f) return DynamicCoverColor.FallbackSonora
      val avg = ((grayR + grayG + grayB) / (3f * grayWeight) / 255f).coerceIn(0.32f, 0.72f)
      val neutralSeed = SonoraDynamicColorScheme.hslToColor(225f, 0.09f, avg)
      val neutralLight = SonoraDynamicColorScheme.hslToColor(225f, 0.14f, (avg + 0.12f).coerceIn(0.54f, 0.78f))
      return DynamicCoverColor(
        seedColor = neutralSeed,
        lightColor = neutralLight,
        isMonochrome = true,
      )
    }

    // Blend adjacent neighbor buckets within +/-15° for clean representative dominant color
    val prevBucket = (bestBucket - 1 + THEME_HUE_BUCKETS) % THEME_HUE_BUCKETS
    val nextBucket = (bestBucket + 1) % THEME_HUE_BUCKETS
    var accW = weightSum[bestBucket]
    var accR = rSum[bestBucket]
    var accG = gSum[bestBucket]
    var accB = bSum[bestBucket]
    if (weightSum[prevBucket] >= weightSum[bestBucket] * 0.45f) {
      accW += weightSum[prevBucket]
      accR += rSum[prevBucket]
      accG += gSum[prevBucket]
      accB += bSum[prevBucket]
    }
    if (weightSum[nextBucket] >= weightSum[bestBucket] * 0.45f) {
      accW += weightSum[nextBucket]
      accR += rSum[nextBucket]
      accG += gSum[nextBucket]
      accB += bSum[nextBucket]
    }

    val rawDominant =
      Color(
        red = (accR / accW / 255f).coerceIn(0f, 1f),
        green = (accG / accW / 255f).coerceIn(0f, 1f),
        blue = (accB / accW / 255f).coerceIn(0f, 1f),
      )
    val hsl = SonoraDynamicColorScheme.colorToHsl(rawDominant)
    val seedColor =
      SonoraDynamicColorScheme.hslToColor(
        h = hsl[0],
        s = hsl[1].coerceIn(0.32f, 0.86f),
        l = hsl[2].coerceIn(0.34f, 0.62f),
      )
    val lightColor =
      SonoraDynamicColorScheme.hslToColor(
        h = hsl[0],
        s = hsl[1].coerceIn(0.45f, 0.90f),
        l = (hsl[2] + 0.14f).coerceIn(0.54f, 0.78f),
      )
    return DynamicCoverColor(
      seedColor = seedColor,
      lightColor = lightColor,
      isMonochrome = false,
    )
  }

  /**
   * Deterministic, dependency-free dominant palette extraction using saturation-weighted hue
   * clustering. Guarantees luminous, harmonious colors without random jumps.
   */
  fun extractPaletteFromArgbPixels(pixels: IntArray): EdgeVisualPalette {
    if (pixels.isEmpty()) return EdgeVisualPalette.DefaultSonoraSync

    val weightSum = FloatArray(HUE_BUCKETS)
    val rSum = FloatArray(HUE_BUCKETS)
    val gSum = FloatArray(HUE_BUCKETS)
    val bSum = FloatArray(HUE_BUCKETS)
    var validCount = 0
    var grayWeight = 0f
    var grayR = 0f
    var grayG = 0f
    var grayB = 0f
    val hsv = FloatArray(3)

    for (argb in pixels) {
      val a = (argb ushr 24) and 0xFF
      if (a < 128) continue

      val r = (argb ushr 16) and 0xFF
      val g = (argb ushr 8) and 0xFF
      val b = argb and 0xFF
      rgbToHsv(r, g, b, hsv)

      val hue = hsv[0]
      val sat = hsv[1]
      val value = hsv[2]

      // Ignore extreme dead-black pixels; soften very bright white washouts
      if (value < 0.08f) continue
      validCount++

      val valueFactor =
        when {
          value < 0.25f -> value / 0.25f
          value > 0.94f -> 0.45f
          else -> 1.0f
        }

      if (sat < 0.14f) {
        val w = 0.25f * valueFactor
        grayWeight += w
        grayR += r * w
        grayG += g * w
        grayB += b * w
        continue
      }

      val bucket = ((hue / 360f) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
      val weight = (0.35f + sat * sat * 2.4f) * valueFactor
      weightSum[bucket] += weight
      rSum[bucket] += r * weight
      gSum[bucket] += g * weight
      bSum[bucket] += b * weight
    }

    if (validCount == 0) return EdgeVisualPalette.DefaultSonoraSync

    // Collect scored chromatic buckets
    val rankedBuckets =
      (0 until HUE_BUCKETS)
        .filter { weightSum[it] > 0.001f }
        .sortedByDescending { weightSum[it] }

    if (rankedBuckets.isEmpty()) {
      // Pure monochrome artwork: build refined cool-silver / slate harmonic palette
      if (grayWeight <= 0.001f) return EdgeVisualPalette.DefaultSonoraSync
      val avg = (grayR + grayG + grayB) / (3f * grayWeight) / 255f
      val baseLight = avg.coerceIn(0.48f, 0.78f)
      return EdgeVisualPalette(
        primary = hslToColor(232f, 0.18f, baseLight),
        secondary = hslToColor(258f, 0.22f, (baseLight - 0.08f).coerceIn(0.36f, 0.70f)),
        accent = hslToColor(210f, 0.26f, (baseLight + 0.08f).coerceIn(0.55f, 0.85f)),
        glow = hslToColor(240f, 0.28f, (baseLight + 0.04f).coerceIn(0.52f, 0.82f)),
      )
    }

    val primaryBucket = rankedBuckets.first()
    val primaryColor = bucketColor(primaryBucket, weightSum, rSum, gSum, bSum)
    val primaryHsl = colorToHsl(primaryColor)

    val secondaryBucket =
      rankedBuckets.drop(1).firstOrNull { candidate ->
        hueDistance(candidate, primaryBucket) >= 2
      }
    val secondaryColor =
      if (secondaryBucket != null && weightSum[secondaryBucket] >= weightSum[primaryBucket] * 0.12f) {
        normalizeEdgeColor(bucketColor(secondaryBucket, weightSum, rSum, gSum, bSum), minLight = 0.45f, maxLight = 0.70f)
      } else {
        // Analogous harmonic partner (+32°)
        hslToColor(
          (primaryHsl[0] + 32f) % 360f,
          (primaryHsl[1] * 0.92f).coerceIn(0.52f, 0.90f),
          primaryHsl[2].coerceIn(0.48f, 0.68f),
        )
      }

    val accentBucket =
      rankedBuckets.drop(1).firstOrNull { candidate ->
        candidate != secondaryBucket &&
          hueDistance(candidate, primaryBucket) >= 3 &&
          (secondaryBucket == null || hueDistance(candidate, secondaryBucket) >= 2)
      }
    val accentColor =
      if (accentBucket != null && weightSum[accentBucket] >= weightSum[primaryBucket] * 0.08f) {
        normalizeEdgeColor(bucketColor(accentBucket, weightSum, rSum, gSum, bSum), minLight = 0.54f, maxLight = 0.76f)
      } else {
        // Split-analogous luminous accent (-36°)
        hslToColor(
          (primaryHsl[0] + 324f) % 360f,
          (primaryHsl[1] * 1.05f).coerceIn(0.58f, 0.92f),
          (primaryHsl[2] + 0.10f).coerceIn(0.56f, 0.78f),
        )
      }

    val normalizedPrimary = normalizeEdgeColor(primaryColor, minLight = 0.44f, maxLight = 0.68f)
    val glowColor =
      hslToColor(
        primaryHsl[0],
        (primaryHsl[1] * 1.1f).coerceIn(0.55f, 0.95f),
        (primaryHsl[2] + 0.14f).coerceIn(0.58f, 0.80f),
      )

    return EdgeVisualPalette(
      primary = normalizedPrimary,
      secondary = secondaryColor,
      accent = accentColor,
      glow = glowColor,
    )
  }

  private fun hueDistance(b1: Int, b2: Int): Int {
    val diff = abs(b1 - b2)
    return min(diff, HUE_BUCKETS - diff)
  }

  private fun bucketColor(
    bucket: Int,
    weightSum: FloatArray,
    rSum: FloatArray,
    gSum: FloatArray,
    bSum: FloatArray,
  ): Color {
    val w = weightSum[bucket].coerceAtLeast(0.001f)
    return Color(
      red = (rSum[bucket] / w / 255f).coerceIn(0f, 1f),
      green = (gSum[bucket] / w / 255f).coerceIn(0f, 1f),
      blue = (bSum[bucket] / w / 255f).coerceIn(0f, 1f),
    )
  }

  private fun normalizeEdgeColor(color: Color, minLight: Float, maxLight: Float): Color {
    val hsl = colorToHsl(color)
    return hslToColor(
      h = hsl[0],
      s = hsl[1].coerceIn(0.45f, 0.92f),
      l = hsl[2].coerceIn(minLight, maxLight),
    )
  }

  private fun rgbToHsv(r: Int, g: Int, b: Int, out: FloatArray) {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val maxC = max(rf, max(gf, bf))
    val minC = min(rf, min(gf, bf))
    val delta = maxC - minC

    val h =
      when {
        delta == 0f -> 0f
        maxC == rf -> 60f * (((gf - bf) / delta + 6f) % 6f)
        maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
        else -> 60f * (((rf - gf) / delta) + 4f)
      }
    val s = if (maxC == 0f) 0f else delta / maxC
    out[0] = h
    out[1] = s
    out[2] = maxC
  }

  private fun colorToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val l = (maxC + minC) * 0.5f

    val h =
      when {
        delta == 0f -> 0f
        maxC == r -> 60f * (((g - b) / delta + 6f) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
      }
    val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
    return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
  }

  private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs(((hue / 60f) % 2f) - 1f))
    val m = l - c * 0.5f

    val (r1, g1, b1) =
      when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
      }
    return Color(
      red = (r1 + m).coerceIn(0f, 1f),
      green = (g1 + m).coerceIn(0f, 1f),
      blue = (b1 + m).coerceIn(0f, 1f),
    )
  }
}
