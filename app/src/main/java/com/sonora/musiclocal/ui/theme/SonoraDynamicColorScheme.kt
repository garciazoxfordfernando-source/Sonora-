package com.sonora.musiclocal.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Immutable
data class DynamicCoverColor(
  val seedColor: Color,
  val lightColor: Color,
  val isMonochrome: Boolean = false,
) {
  val seedArgb: Int
    get() = seedColor.toArgb()

  companion object {
    val FallbackSonora =
      DynamicCoverColor(
        seedColor = CoralPrimaryDark,
        lightColor = CoralPrimaryDark,
        isMonochrome = false,
      )

    fun fromSeedArgb(argb: Int, isMonochrome: Boolean = false): DynamicCoverColor {
      val seed = Color(argb)
      val hsl = SonoraDynamicColorScheme.colorToHsl(seed)
      val mono = isMonochrome || hsl[1] < 0.12f
      val light =
        if (mono) {
          SonoraDynamicColorScheme.hslToColor(230f, 0.14f, hsl[2].coerceIn(0.55f, 0.78f))
        } else {
          SonoraDynamicColorScheme.hslToColor(
            h = hsl[0],
            s = hsl[1].coerceIn(0.45f, 0.90f),
            l = (hsl[2] + 0.12f).coerceIn(0.54f, 0.76f),
          )
        }
      return DynamicCoverColor(seedColor = seed, lightColor = light, isMonochrome = mono)
    }
  }
}

/**
 * Dependency-free Material 3 You (Material You) tonal palette & ColorScheme generator.
 *
 * Derives full harmonious dark and light ColorSchemes from a song cover's dominant background
 * color and enforces WCAG 2.1 contrast ratios (>= 4.5:1 on interactive/text pairs, >= 7.0:1 on
 * primary reading surfaces) across all hues (from bright yellow to deep indigo).
 */
object SonoraDynamicColorScheme {
  private const val MIN_TEXT_CONTRAST = 4.5f
  private const val MIN_BODY_CONTRAST = 7.0f

  fun generate(coverColor: DynamicCoverColor, darkTheme: Boolean): ColorScheme {
    val seedHsl = colorToHsl(coverColor.seedColor)
    val hue = seedHsl[0]
    val mono = coverColor.isMonochrome || seedHsl[1] < 0.11f

    val primarySat = if (mono) 0.10f else seedHsl[1].coerceIn(0.42f, 0.84f)
    val secondaryHue = (hue + 14f) % 360f
    val secondarySat = if (mono) 0.08f else (primarySat * 0.54f).coerceIn(0.22f, 0.46f)
    val tertiaryHue = (hue + 44f) % 360f
    val tertiarySat = if (mono) 0.14f else (primarySat * 0.72f).coerceIn(0.30f, 0.62f)
    val neutralSat = if (mono) 0.03f else 0.08f
    val neutralVariantSat = if (mono) 0.05f else 0.14f

    return if (darkTheme) {
      buildDarkScheme(
        hue = hue,
        primarySat = primarySat,
        secondaryHue = secondaryHue,
        secondarySat = secondarySat,
        tertiaryHue = tertiaryHue,
        tertiarySat = tertiarySat,
        neutralSat = neutralSat,
        neutralVariantSat = neutralVariantSat,
      )
    } else {
      buildLightScheme(
        hue = hue,
        primarySat = primarySat,
        secondaryHue = secondaryHue,
        secondarySat = secondarySat,
        tertiaryHue = tertiaryHue,
        tertiarySat = tertiarySat,
        neutralSat = neutralSat,
        neutralVariantSat = neutralVariantSat,
      )
    }
  }

  private fun buildDarkScheme(
    hue: Float,
    primarySat: Float,
    secondaryHue: Float,
    secondarySat: Float,
    tertiaryHue: Float,
    tertiarySat: Float,
    neutralSat: Float,
    neutralVariantSat: Float,
  ): ColorScheme {
    val background = hslToColor(hue, neutralSat, 0.065f)
    val surface = background
    val surfaceDim = hslToColor(hue, neutralSat, 0.045f)
    val surfaceBright = hslToColor(hue, neutralSat, 0.21f)
    val surfaceContainerLowest = hslToColor(hue, neutralSat, 0.04f)
    val surfaceContainerLow = hslToColor(hue, neutralSat, 0.095f)
    val surfaceContainer = hslToColor(hue, neutralSat * 1.15f, 0.125f)
    val surfaceContainerHigh = hslToColor(hue, neutralSat * 1.25f, 0.165f)
    val surfaceContainerHighest = hslToColor(hue, neutralSat * 1.35f, 0.21f)
    val surfaceVariant = hslToColor(hue, neutralVariantSat, 0.22f)

    val onBackground = ensureLightnessContrast(hslToColor(hue, neutralSat, 0.92f), background, MIN_BODY_CONTRAST, preferLighter = true)
    val onSurface = onBackground
    val onSurfaceVariant = ensureLightnessContrast(hslToColor(hue, neutralVariantSat, 0.78f), surfaceContainer, MIN_TEXT_CONTRAST, preferLighter = true)

    val primary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.74f), surfaceContainerHigh, MIN_TEXT_CONTRAST, preferLighter = true)
    val onPrimary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.14f), primary, MIN_TEXT_CONTRAST, preferLighter = false)
    val primaryContainer = hslToColor(hue, (primarySat * 0.85f).coerceIn(0.08f, 0.72f), 0.26f)
    val onPrimaryContainer = ensureLightnessContrast(hslToColor(hue, primarySat, 0.91f), primaryContainer, MIN_TEXT_CONTRAST, preferLighter = true)

    val secondary = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.74f), surfaceContainerHigh, MIN_TEXT_CONTRAST, preferLighter = true)
    val onSecondary = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.15f), secondary, MIN_TEXT_CONTRAST, preferLighter = false)
    val secondaryContainer = hslToColor(secondaryHue, secondarySat, 0.25f)
    val onSecondaryContainer = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.90f), secondaryContainer, MIN_TEXT_CONTRAST, preferLighter = true)

    val tertiary = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.76f), surfaceContainerHigh, MIN_TEXT_CONTRAST, preferLighter = true)
    val onTertiary = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.15f), tertiary, MIN_TEXT_CONTRAST, preferLighter = false)
    val tertiaryContainer = hslToColor(tertiaryHue, tertiarySat, 0.26f)
    val onTertiaryContainer = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.91f), tertiaryContainer, MIN_TEXT_CONTRAST, preferLighter = true)

    val outline = hslToColor(hue, neutralVariantSat, 0.50f)
    val outlineVariant = hslToColor(hue, neutralVariantSat, 0.27f)
    val inverseSurface = hslToColor(hue, neutralSat, 0.90f)
    val inverseOnSurface = ensureLightnessContrast(hslToColor(hue, neutralSat, 0.16f), inverseSurface, MIN_TEXT_CONTRAST, preferLighter = false)
    val inversePrimary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.40f), inverseSurface, MIN_TEXT_CONTRAST, preferLighter = false)

    return darkColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = primaryContainer,
      onPrimaryContainer = onPrimaryContainer,
      inversePrimary = inversePrimary,
      secondary = secondary,
      onSecondary = onSecondary,
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = onSecondaryContainer,
      tertiary = tertiary,
      onTertiary = onTertiary,
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = onTertiaryContainer,
      background = background,
      onBackground = onBackground,
      surface = surface,
      onSurface = onSurface,
      surfaceVariant = surfaceVariant,
      onSurfaceVariant = onSurfaceVariant,
      surfaceTint = primary,
      inverseSurface = inverseSurface,
      inverseOnSurface = inverseOnSurface,
      surfaceDim = surfaceDim,
      surfaceBright = surfaceBright,
      surfaceContainerLowest = surfaceContainerLowest,
      surfaceContainerLow = surfaceContainerLow,
      surfaceContainer = surfaceContainer,
      surfaceContainerHigh = surfaceContainerHigh,
      surfaceContainerHighest = surfaceContainerHighest,
      outline = outline,
      outlineVariant = outlineVariant,
    )
  }

  private fun buildLightScheme(
    hue: Float,
    primarySat: Float,
    secondaryHue: Float,
    secondarySat: Float,
    tertiaryHue: Float,
    tertiarySat: Float,
    neutralSat: Float,
    neutralVariantSat: Float,
  ): ColorScheme {
    val background = hslToColor(hue, neutralSat * 0.85f, 0.972f)
    val surface = background
    val surfaceDim = hslToColor(hue, neutralSat, 0.88f)
    val surfaceBright = hslToColor(hue, neutralSat * 0.7f, 0.985f)
    val surfaceContainerLowest = Color(0xFFFFFFFF)
    val surfaceContainerLow = hslToColor(hue, neutralSat * 0.95f, 0.948f)
    val surfaceContainer = hslToColor(hue, neutralSat * 1.15f, 0.922f)
    val surfaceContainerHigh = hslToColor(hue, neutralSat * 1.25f, 0.892f)
    val surfaceContainerHighest = hslToColor(hue, neutralSat * 1.35f, 0.862f)
    val surfaceVariant = hslToColor(hue, neutralVariantSat, 0.885f)

    val onBackground = ensureLightnessContrast(hslToColor(hue, neutralSat, 0.11f), background, MIN_BODY_CONTRAST, preferLighter = false)
    val onSurface = onBackground
    val onSurfaceVariant = ensureLightnessContrast(hslToColor(hue, neutralVariantSat, 0.30f), surfaceContainer, MIN_TEXT_CONTRAST, preferLighter = false)

    val primary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.39f), surfaceContainer, MIN_TEXT_CONTRAST, preferLighter = false)
    val onPrimary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.98f), primary, MIN_TEXT_CONTRAST, preferLighter = true)
    val primaryContainer = hslToColor(hue, (primarySat * 0.90f).coerceIn(0.10f, 0.78f), 0.88f)
    val onPrimaryContainer = ensureLightnessContrast(hslToColor(hue, primarySat, 0.13f), primaryContainer, MIN_TEXT_CONTRAST, preferLighter = false)

    val secondary = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.38f), surfaceContainer, MIN_TEXT_CONTRAST, preferLighter = false)
    val onSecondary = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.98f), secondary, MIN_TEXT_CONTRAST, preferLighter = true)
    val secondaryContainer = hslToColor(secondaryHue, secondarySat, 0.88f)
    val onSecondaryContainer = ensureLightnessContrast(hslToColor(secondaryHue, secondarySat, 0.14f), secondaryContainer, MIN_TEXT_CONTRAST, preferLighter = false)

    val tertiary = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.39f), surfaceContainer, MIN_TEXT_CONTRAST, preferLighter = false)
    val onTertiary = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.98f), tertiary, MIN_TEXT_CONTRAST, preferLighter = true)
    val tertiaryContainer = hslToColor(tertiaryHue, tertiarySat, 0.89f)
    val onTertiaryContainer = ensureLightnessContrast(hslToColor(tertiaryHue, tertiarySat, 0.14f), tertiaryContainer, MIN_TEXT_CONTRAST, preferLighter = false)

    val outline = hslToColor(hue, neutralVariantSat, 0.48f)
    val outlineVariant = hslToColor(hue, neutralVariantSat, 0.78f)
    val inverseSurface = hslToColor(hue, neutralSat, 0.18f)
    val inverseOnSurface = ensureLightnessContrast(hslToColor(hue, neutralSat, 0.93f), inverseSurface, MIN_TEXT_CONTRAST, preferLighter = true)
    val inversePrimary = ensureLightnessContrast(hslToColor(hue, primarySat, 0.76f), inverseSurface, MIN_TEXT_CONTRAST, preferLighter = true)

    return lightColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = primaryContainer,
      onPrimaryContainer = onPrimaryContainer,
      inversePrimary = inversePrimary,
      secondary = secondary,
      onSecondary = onSecondary,
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = onSecondaryContainer,
      tertiary = tertiary,
      onTertiary = onTertiary,
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = onTertiaryContainer,
      background = background,
      onBackground = onBackground,
      surface = surface,
      onSurface = onSurface,
      surfaceVariant = surfaceVariant,
      onSurfaceVariant = onSurfaceVariant,
      surfaceTint = primary,
      inverseSurface = inverseSurface,
      inverseOnSurface = inverseOnSurface,
      surfaceDim = surfaceDim,
      surfaceBright = surfaceBright,
      surfaceContainerLowest = surfaceContainerLowest,
      surfaceContainerLow = surfaceContainerLow,
      surfaceContainer = surfaceContainer,
      surfaceContainerHigh = surfaceContainerHigh,
      surfaceContainerHighest = surfaceContainerHighest,
      outline = outline,
      outlineVariant = outlineVariant,
    )
  }

  fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = relativeLuminance(foreground)
    val l2 = relativeLuminance(background)
    val bright = max(l1, l2)
    val dark = min(l1, l2)
    return (bright + 0.05f) / (dark + 0.05f)
  }

  fun relativeLuminance(color: Color): Float {
    val r = linearizeChannel(color.red)
    val g = linearizeChannel(color.green)
    val b = linearizeChannel(color.blue)
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
  }

  private fun linearizeChannel(c: Float): Float =
    if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()

  private fun ensureLightnessContrast(
    candidate: Color,
    against: Color,
    minContrast: Float,
    preferLighter: Boolean,
  ): Color {
    if (contrastRatio(candidate, against) >= minContrast) return candidate
    val hsl = colorToHsl(candidate)
    var low = if (preferLighter) hsl[2] else 0.02f
    var high = if (preferLighter) 0.99f else hsl[2]
    var best = hslToColor(hsl[0], hsl[1], if (preferLighter) 0.99f else 0.02f)

    repeat(14) {
      val mid = (low + high) * 0.5f
      val trial = hslToColor(hsl[0], hsl[1], mid)
      val ratio = contrastRatio(trial, against)
      if (ratio >= minContrast) {
        best = trial
        if (preferLighter) {
          high = mid
        } else {
          low = mid
        }
      } else {
        if (preferLighter) {
          low = mid
        } else {
          high = mid
        }
      }
    }
    return best
  }

  internal fun colorToHsl(color: Color): FloatArray {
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

  internal fun hslToColor(h: Float, s: Float, l: Float): Color {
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
