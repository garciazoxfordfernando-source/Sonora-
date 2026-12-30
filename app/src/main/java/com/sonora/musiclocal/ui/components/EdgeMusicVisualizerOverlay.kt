package com.sonora.musiclocal.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.ScreenShapeManager
import kotlin.math.roundToInt

/**
 * Legacy-compatible layout geometry contract retained for unit tests and geometric invariants.
 */
data class EdgeVisualizerMetrics(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val safeWidth: Float,
  val safeHeight: Float,
  val baseThicknessPx: Float,
  val maxBandThicknessPx: Float,
  val glowThicknessPx: Float,
  val horizontalBarCount: Int,
  val verticalBarCount: Int,
) {
  val isValid: Boolean
    get() = safeWidth > 20f && safeHeight > 20f && maxBandThicknessPx > 0f

  fun clampBarLength(energy: Float): Float {
    val e = energy.coerceIn(0f, 1f)
    return (baseThicknessPx + (maxBandThicknessPx - baseThicknessPx) * e)
      .coerceIn(baseThicknessPx, maxBandThicknessPx)
  }
}

object EdgeVisualizerLayout {
  private const val MAX_CENTER_PENETRATION_RATIO = 0.085f
  private const val BAND_SCALE_RATIO = 0.068f

  fun computeMetrics(
    widthPx: Float,
    heightPx: Float,
    safeLeftPx: Float,
    safeTopPx: Float,
    safeRightPx: Float,
    safeBottomPx: Float,
    density: Float,
  ): EdgeVisualizerMetrics {
    val safeLeft = safeLeftPx.coerceIn(0f, (widthPx * 0.2f).coerceAtLeast(0f))
    val safeTop = safeTopPx.coerceIn(0f, (heightPx * 0.2f).coerceAtLeast(0f))
    val safeRight = (widthPx - safeRightPx.coerceIn(0f, (widthPx * 0.2f).coerceAtLeast(0f)))
      .coerceAtLeast(safeLeft)
    val safeBottom = (heightPx - safeBottomPx.coerceIn(0f, (heightPx * 0.2f).coerceAtLeast(0f)))
      .coerceAtLeast(safeTop)

    val safeWidth = (safeRight - safeLeft).coerceAtLeast(0f)
    val safeHeight = (safeBottom - safeTop).coerceAtLeast(0f)
    val minDim = minOf(safeWidth, safeHeight)
    val pxPerDp = density.coerceAtLeast(0.75f)

    val absoluteMaxPx = minDim * MAX_CENTER_PENETRATION_RATIO
    val desiredMaxPx = (minDim * BAND_SCALE_RATIO).coerceIn(14f * pxPerDp, 38f * pxPerDp)
    val maxBandPx = minOf(desiredMaxPx, absoluteMaxPx).coerceAtLeast(0f)
    val basePx = minOf((minDim * 0.009f).coerceIn(2f * pxPerDp, 5f * pxPerDp), maxBandPx * 0.45f)
    val glowPx = minOf(maxBandPx * 1.25f, minDim * 0.095f)

    val hBars = (safeWidth / (22f * pxPerDp)).roundToInt().coerceIn(8, 28)
    val vBars = (safeHeight / (22f * pxPerDp)).roundToInt().coerceIn(8, 36)

    return EdgeVisualizerMetrics(
      left = safeLeft,
      top = safeTop,
      right = safeRight,
      bottom = safeBottom,
      safeWidth = safeWidth,
      safeHeight = safeHeight,
      baseThicknessPx = basePx,
      maxBandThicknessPx = maxBandPx,
      glowThicknessPx = glowPx,
      horizontalBarCount = hBars,
      verticalBarCount = vBars,
    )
  }
}

/**
 * In-app continuous rounded edge music visualizer powered by the EXACT same
 * [EffectAnimationEngine], [EffectRenderer.drawUnified], and [ScreenShapeManager] pipeline as
 * previews and the system overlay.
 *
 * - Never restarts animation or drops frames when theme/Dynamic UI or effect configuration changes.
 * - Cross-fades smoothly between effects.
 * - Draws strictly around the rounded perimeter including status bar and navigation bar.
 */
@Composable
fun EdgeMusicVisualizerOverlay(
  isVisible: Boolean,
  isPlaying: Boolean,
  syncEnabled: Boolean,
  coverPalette: EdgeVisualPalette,
  effect: VisualizerEffect = VisualizerEffect.EQUALIZER,
  effectConfig: EffectConfiguration = EffectConfiguration.defaultFor(effect),
  lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  hasAudioSession: Boolean = true,
  overridePalette: EdgeVisualPalette? = null,
  onObservingChanged: (Boolean) -> Unit,
  onReadFeatures: (MusicalFeatureState) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!isVisible) {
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
        Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> isLifecycleStarted = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      onObservingChanged(false)
    }
  }

  val shouldAnimate = isPlaying && isLifecycleStarted

  DisposableEffect(shouldAnimate) {
    onObservingChanged(shouldAnimate)
    onDispose {
      if (shouldAnimate) {
        onObservingChanged(false)
      }
    }
  }

  val isRainbowMode = effectConfig.colorMode == VisualizerColorMode.MUSICAL_RAINBOW
  val basePalette =
    if (syncEnabled || isRainbowMode) coverPalette else EdgeVisualPalette.defaultForEffect(effect)
  val targetPalette = overridePalette ?: basePalette
  val colorTransitionDuration = if (overridePalette != null) 280 else 650
  val colorTransition = remember(colorTransitionDuration) {
    tween<Color>(durationMillis = colorTransitionDuration, easing = FastOutSlowInEasing)
  }

  val animPrimary by animateColorAsState(targetPalette.primary, colorTransition, label = "edge_primary")
  val animSecondary by animateColorAsState(targetPalette.secondary, colorTransition, label = "edge_secondary")
  val animAccent by animateColorAsState(targetPalette.accent, colorTransition, label = "edge_accent")
  val animGlow by animateColorAsState(targetPalette.glow, colorTransition, label = "edge_glow")

  val engine = remember { EffectAnimationEngine() }
  val renderState = remember { EffectRenderState() }
  val frameTick = remember { mutableIntStateOf(0) }
  val latestConfig by rememberUpdatedState(effectConfig)
  val latestLightingSettings by rememberUpdatedState(lightingSettings)
  val latestHasAudioSession by rememberUpdatedState(hasAudioSession)
  val latestPlaying by rememberUpdatedState(shouldAnimate)
  val latestSourcePalette by rememberUpdatedState(targetPalette)

  LaunchedEffect(effect) {
    engine.setEffect(effect, snapImmediately = false)
  }

  LaunchedEffect(targetPalette) {
    engine.setSourcePalette(targetPalette)
  }

  LaunchedEffect(shouldAnimate) {
    if (!shouldAnimate) {
      // Decay gracefully to resting hairline when paused/stopped without sudden disappearance
      var lastNanos = 0L
      repeat(24) {
        withFrameNanos { nanos ->
          val dt =
            if (lastNanos == 0L) 1f / 60f
            else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
          lastNanos = nanos
          engine.step(
            dtSecRaw = dt,
            isPlaying = false,
            config = latestConfig,
            readRawFeatures = null,
            isPreviewFallbackWhenPaused = false,
            lightingSettings = latestLightingSettings,
            hasAudioSession = latestHasAudioSession,
          )
          frameTick.intValue++
        }
      }
      return@LaunchedEffect
    }

    var lastFrameNanos = 0L
    while (true) {
      withFrameNanos { frameNanos ->
        val dtSec =
          if (lastFrameNanos == 0L) 1f / 60f
          else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
        lastFrameNanos = frameNanos
        engine.setSourcePalette(latestSourcePalette)
        engine.step(
          dtSecRaw = dtSec,
          isPlaying = latestPlaying,
          config = latestConfig,
          readRawFeatures = onReadFeatures,
          isPreviewFallbackWhenPaused = false,
          lightingSettings = latestLightingSettings,
          hasAudioSession = latestHasAudioSession,
        )
        frameTick.intValue++
      }
    }
  }

  val view = LocalView.current
  val density = LocalDensity.current
  val cachedGeometryRef = remember { arrayOfNulls<com.sonora.musiclocal.ui.util.ScreenShapeGeometry>(1) }
  var cachedGeoDensity by remember { androidx.compose.runtime.mutableFloatStateOf(-1f) }

  Canvas(
    modifier =
      modifier
        .fillMaxSize()
        .testTag("edge_music_visualizer"),
  ) {
    @Suppress("UNUSED_EXPRESSION")
    frameTick.intValue

    val existing = cachedGeometryRef[0]
    val geometry =
      if (existing != null && existing.widthPx == size.width && existing.heightPx == size.height && cachedGeoDensity == density.density) {
        existing
      } else {
        ScreenShapeManager.fromView(view).let { raw ->
          if (raw.widthPx == size.width && raw.heightPx == size.height) raw
          else ScreenShapeManager.compute(size.width, size.height, density.density)
        }.also {
          cachedGeometryRef[0] = it
          cachedGeoDensity = density.density
        }
      }
    if (!geometry.isValid) return@Canvas

    drawIntoCanvas { canvas ->
      EffectRenderer.drawUnified(
        canvas = canvas.nativeCanvas,
        state = renderState,
        engine = engine,
        geometry = geometry,
        config = latestConfig,
        primaryArgb = animPrimary.toArgb(),
        secondaryArgb = animSecondary.toArgb(),
        accentArgb = animAccent.toArgb(),
        glowArgb = animGlow.toArgb(),
        syncEnabled = syncEnabled || overridePalette != null,
        isPreview = false,
        lightingSettings = latestLightingSettings,
      )
    }
  }
}

/**
 * Clearly visible Music Sync toggle button displaying ON/OFF state with dynamic palette indicator.
 */
@Composable
fun MusicSyncToggleButton(
  enabled: Boolean,
  activePalette: EdgeVisualPalette,
  compact: Boolean = false,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accentColor by
    animateColorAsState(
      targetValue = if (enabled) activePalette.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
      label = "sync_btn_accent",
    )
  val containerColor by
    animateColorAsState(
      targetValue =
        if (enabled) activePalette.primary.copy(alpha = 0.22f)
        else MaterialTheme.colorScheme.surfaceContainer,
      animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
      label = "sync_btn_bg",
    )
  val borderColor by
    animateColorAsState(
      targetValue =
        if (enabled) activePalette.accent
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
      animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
      label = "sync_btn_border",
    )

  val stateDescription =
    if (enabled) "Sincronización musical activada. Colores sincronizados con la portada."
    else "Sincronización musical desactivada. Colores normales del efecto."

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = containerColor,
    border = BorderStroke(if (enabled) 1.5.dp else 1.dp, borderColor),
    modifier =
      modifier
        .heightIn(min = 48.dp)
        .semantics { contentDescription = stateDescription }
        .clip(RoundedCornerShape(14.dp))
        .clickable(role = Role.Switch, onClick = onToggle)
        .testTag("music_sync_toggle_btn"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier =
          Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (enabled) activePalette.accent else MaterialTheme.colorScheme.outline),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Icon(
        imageVector = Icons.Rounded.AutoAwesome,
        contentDescription = null,
        tint = accentColor,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(5.dp))
      Text(
        text =
          when {
            compact -> "Sync"
            enabled -> "Sync ON"
            else -> "Sync OFF"
          },
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}
