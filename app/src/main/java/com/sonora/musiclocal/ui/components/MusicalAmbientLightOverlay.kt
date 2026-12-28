package com.sonora.musiclocal.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer
import kotlin.math.roundToInt

/**
 * Pure intensity-to-alpha/scale mapping for Sonora's single subtle Material 3 You musical light.
 * Kept pure for deterministic unit testing and zero per-frame allocations.
 */
internal object MusicalLightMath {
  fun computeAlpha(
    intensity: Float,
    beat: Float,
    darkTheme: Boolean,
  ): Float {
    val safeIntensity = intensity.coerceIn(0f, 1f)
    val safeBeat = beat.coerceIn(0f, 1f)
    return if (darkTheme) {
      (0.13f + safeIntensity * 0.11f + safeBeat * 0.08f).coerceIn(0.13f, 0.32f)
    } else {
      (0.09f + safeIntensity * 0.08f + safeBeat * 0.05f).coerceIn(0.09f, 0.22f)
    }
  }

  fun computeRadiusScale(
    intensity: Float,
    beat: Float,
  ): Float {
    val safeIntensity = intensity.coerceIn(0f, 1f)
    val safeBeat = beat.coerceIn(0f, 1f)
    return (1.0f + safeIntensity * 0.10f + safeBeat * 0.08f).coerceIn(1.0f, 1.18f)
  }
}

/**
 * Single subtle Material 3 You musical light overlay.
 *
 * - Renders ONLY ONE soft ambient light matched to the dominant cover color.
 * - Uses exclusively Sonora's internal [AudioVisualizerAnalyzer] frame data.
 * - Reads frame state strictly in the Canvas draw phase (0 parent recompositions).
 * - Paces updates cleanly at ~30 fps when playing to preserve battery, and halts its coroutine
 *   loop completely once paused or ended while preserving the static cover color ambiance.
 */
@Composable
fun MusicalAmbientLightOverlay(
  isEnabled: Boolean,
  isPlaying: Boolean,
  lightColor: Color,
  darkTheme: Boolean,
  onObservingChanged: (Boolean) -> Unit,
  onReadFrame: (AudioVisualFrameBuffer) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!isEnabled) {
    DisposableEffect(Unit) {
      onObservingChanged(false)
      onDispose {}
    }
    return
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  var isLifecycleStarted by remember {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isLifecycleStarted = true
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      onObservingChanged(false)
    }
  }

  val shouldReact = isPlaying && isLifecycleStarted

  DisposableEffect(shouldReact) {
    onObservingChanged(shouldReact)
    onDispose {
      if (shouldReact) {
        onObservingChanged(false)
      }
    }
  }

  val animatedColor by
    animateColorAsState(
      targetValue = lightColor,
      animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
      label = "musical_light_color",
    )

  val frameBuffer = remember { AudioVisualFrameBuffer(AudioVisualizerAnalyzer.SEGMENT_COUNT) }
  val energyState = remember { FloatArray(2) } // [0] = smoothedIntensity, [1] = smoothedBeat
  val frameTick = remember { mutableIntStateOf(0) }

  // Cached native drawing primitives to guarantee 0 allocations per frame
  val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
  val shaderMatrix = remember { Matrix() }
  val shaderCache = remember { ShaderCacheHolder() }

  LaunchedEffect(shouldReact) {
    if (!shouldReact) {
      // Smoothly settle reaction to 0 when paused/ended, then exit loop completely (0% CPU idle)
      var lastNanos = 0L
      while (energyState[0] > 0.005f || energyState[1] > 0.005f) {
        withFrameNanos { nanos ->
          if (lastNanos != 0L && (nanos - lastNanos) < 30_000_000L) return@withFrameNanos
          val dt =
            if (lastNanos == 0L) 0.033f
            else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.01f, 0.06f)
          lastNanos = nanos
          val decay = (1f - dt * 6f).coerceIn(0.60f, 0.90f)
          energyState[0] *= decay
          energyState[1] *= decay
          frameTick.intValue++
        }
      }
      energyState[0] = 0f
      energyState[1] = 0f
      frameBuffer.clear()
      frameTick.intValue++
      return@LaunchedEffect
    }

    var lastNanos = 0L
    while (true) {
      withFrameNanos { nanos ->
        // Cap ambient light refresh at ~30 fps for battery & thermal efficiency
        if (lastNanos != 0L && (nanos - lastNanos) < 32_000_000L) return@withFrameNanos
        val dt =
          if (lastNanos == 0L) 0.033f
          else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.01f, 0.06f)
        lastNanos = nanos

        onReadFrame(frameBuffer)

        val targetIntensity = (frameBuffer.overall * 0.65f + frameBuffer.bass * 0.35f).coerceIn(0f, 1f)
        val curIntensity = energyState[0]
        val intensityRate = if (targetIntensity > curIntensity) 9f else 3.5f
        energyState[0] = curIntensity + (targetIntensity - curIntensity) * (dt * intensityRate).coerceIn(0.08f, 0.6f)

        val targetBeat = frameBuffer.beat.coerceIn(0f, 1f)
        val curBeat = energyState[1]
        val beatRate = if (targetBeat > curBeat) 16f else 4.5f
        energyState[1] = curBeat + (targetBeat - curBeat) * (dt * beatRate).coerceIn(0.10f, 0.75f)

        frameTick.intValue++
      }
    }
  }

  Canvas(
    modifier = modifier.fillMaxSize().testTag("musical_ambient_light"),
  ) {
    @Suppress("UNUSED_EXPRESSION")
    frameTick.intValue

    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return@Canvas

    val baseRgb = animatedColor.toArgb() and 0x00FFFFFF
    val shader = shaderCache.obtainShader(w, h, baseRgb)

    val intensity = energyState[0]
    val beat = energyState[1]
    val alpha = MusicalLightMath.computeAlpha(intensity = intensity, beat = beat, darkTheme = darkTheme)
    val scale = MusicalLightMath.computeRadiusScale(intensity = intensity, beat = beat)

    val cx = w * 0.5f
    val cy = h * 0.04f
    shaderMatrix.reset()
    shaderMatrix.setScale(scale, scale, cx, cy)
    shader.setLocalMatrix(shaderMatrix)

    paint.shader = shader
    paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)

    drawIntoCanvas { canvas ->
      canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
    }
  }
}

private class ShaderCacheHolder {
  private var cachedWidth: Float = -1f
  private var cachedHeight: Float = -1f
  private var cachedRgb: Int = -1
  private var cachedShader: RadialGradient? = null

  fun obtainShader(width: Float, height: Float, rgb: Int): RadialGradient {
    val existing = cachedShader
    if (existing != null && cachedWidth == width && cachedHeight == height && cachedRgb == rgb) {
      return existing
    }
    val cx = width * 0.5f
    val cy = height * 0.04f
    val radius = maxOf(width, height) * 0.74f
    val stops =
      intArrayOf(
        (0xFF shl 24) or rgb,
        (0x8A shl 24) or rgb,
        (0x22 shl 24) or rgb,
        0x00000000,
      )
    val positions = floatArrayOf(0f, 0.34f, 0.70f, 1.0f)
    val created =
      RadialGradient(cx, cy, radius, stops, positions, Shader.TileMode.CLAMP)
    cachedWidth = width
    cachedHeight = height
    cachedRgb = rgb
    cachedShader = created
    return created
  }
}
