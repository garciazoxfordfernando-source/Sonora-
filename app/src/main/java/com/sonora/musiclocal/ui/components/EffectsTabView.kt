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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette

/**
 * «Efectos» catalog section presenting all 10 Sonora visual effects (including Neon Grid &
 * Aurora Flow, revamped Frequency Line & 3D Equalizer) using the EXACT unified
 * [EffectAnimationEngine] + [EffectPreviewRenderer] pipeline as the real continuous overlay.
 */
@Composable
fun EffectsTabView(
  selectedEffect: VisualizerEffect,
  effectConfigurations: Map<VisualizerEffect, EffectConfiguration> = emptyMap(),
  lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  isPlaying: Boolean,
  musicSyncEnabled: Boolean,
  activePalette: EdgeVisualPalette,
  displayMode: VisualizerDisplayMode,
  bottomPadding: Dp,
  onSelectEffect: (VisualizerEffect) -> Unit,
  onConfigureEffect: (VisualizerEffect) -> Unit = {},
  onToggleMusicSync: () -> Unit,
  onOpenOverlaySettings: () -> Unit,
  onPreviewObservingChanged: (Boolean) -> Unit,
  onReadFeatures: (MusicalFeatureState) -> Unit,
  modifier: Modifier = Modifier,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  var isStarted by remember {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isStarted = true
        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isStarted = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      onPreviewObservingChanged(false)
    }
  }

  DisposableEffect(isStarted) {
    onPreviewObservingChanged(isStarted)
    onDispose {
      if (isStarted) onPreviewObservingChanged(false)
    }
  }

  val colorAnimSpec = remember { tween<Color>(durationMillis = 600, easing = FastOutSlowInEasing) }
  val animPrimary by animateColorAsState(activePalette.primary, colorAnimSpec, label = "fx_primary")
  val animSecondary by animateColorAsState(activePalette.secondary, colorAnimSpec, label = "fx_secondary")
  val animAccent by animateColorAsState(activePalette.accent, colorAnimSpec, label = "fx_accent")
  val animGlow by animateColorAsState(activePalette.glow, colorAnimSpec, label = "fx_glow")

  // Single shared frame clock + shared render scratch state + per-effect engine instances
  val sharedRenderState = remember { EffectRenderState() }
  val perEffectEngines = remember {
    VisualizerEffect.entries.associateWith { fx ->
      EffectAnimationEngine().apply { setEffect(fx, snapImmediately = true) }
    }
  }
  val sharedRawFeatures = remember { MusicalFeatureState() }
  val frameTick = remember { mutableIntStateOf(0) }
  val latestConfigs by rememberUpdatedState(effectConfigurations)
  val latestLightingSettings by rememberUpdatedState(lightingSettings)
  val latestPlaying by rememberUpdatedState(isPlaying)
  val density = LocalDensity.current

  LaunchedEffect(isStarted) {
    if (!isStarted) return@LaunchedEffect
    var lastNanos = 0L
    while (true) {
      withFrameNanos { nanos ->
        if (!latestPlaying && lastNanos != 0L && (nanos - lastNanos) < 32_000_000L) {
          return@withFrameNanos
        }
        val dtSec =
          if (lastNanos == 0L) 1f / 60f
          else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
        lastNanos = nanos

        if (latestPlaying) {
          onReadFeatures(sharedRawFeatures)
        }
        // Step each card's animation engine with its OWN user-chosen feature mask & speed
        VisualizerEffect.entries.forEach { fx ->
          val cfg = latestConfigs[fx] ?: EffectConfiguration.defaultFor(fx)
          val engine = perEffectEngines[fx] ?: return@forEach
          engine.step(
            dtSecRaw = dtSec,
            isPlaying = latestPlaying,
            config = cfg,
            readRawFeatures = if (latestPlaying) { out -> out.copyFrom(sharedRawFeatures) } else null,
            isPreviewFallbackWhenPaused = true,
            lightingSettings = latestLightingSettings,
            hasAudioSession = true,
          )
        }
        frameTick.intValue++
      }
    }
  }

  val primaryArgb = animPrimary.toArgb()
  val secondaryArgb = animSecondary.toArgb()
  val accentArgb = animAccent.toArgb()
  val glowArgb = animGlow.toArgb()

  LazyVerticalGrid(
    columns = GridCells.Adaptive(minSize = 156.dp),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = modifier.fillMaxSize().testTag("effects_grid"),
  ) {
    item(span = { GridItemSpan(maxLineSpan) }) {
      val activeCfg = effectConfigurations[selectedEffect] ?: EffectConfiguration.defaultFor(selectedEffect)
      EffectsHeaderCard(
        selectedEffect = selectedEffect,
        activeConfig = activeCfg,
        isPlaying = isPlaying,
        musicSyncEnabled = musicSyncEnabled,
        activePalette = activePalette,
        displayMode = displayMode,
        onToggleMusicSync = onToggleMusicSync,
        onConfigureActive = { onConfigureEffect(selectedEffect) },
        onOpenOverlaySettings = onOpenOverlaySettings,
      )
    }

    items(
      items = VisualizerEffect.entries,
      key = { it.name },
    ) { effect ->
      val cfg = effectConfigurations[effect] ?: EffectConfiguration.defaultFor(effect)
      val engine = perEffectEngines[effect] ?: remember { EffectAnimationEngine() }
      val cardDefaultPalette = EdgeVisualPalette.defaultForEffect(effect)
      val useEffectDefault = !musicSyncEnabled && effect == VisualizerEffect.EQUALIZER_3D
      EffectPreviewCard(
        effect = effect,
        config = cfg,
        lightingSettings = latestLightingSettings,
        isSelected = effect == selectedEffect,
        frameTickProvider = { frameTick.intValue },
        renderState = sharedRenderState,
        engine = engine,
        primaryColor = if (useEffectDefault) cardDefaultPalette.primary else animPrimary,
        primaryArgb = if (useEffectDefault) cardDefaultPalette.primary.toArgb() else primaryArgb,
        secondaryArgb = if (useEffectDefault) cardDefaultPalette.secondary.toArgb() else secondaryArgb,
        accentArgb = if (useEffectDefault) cardDefaultPalette.accent.toArgb() else accentArgb,
        glowArgb = if (useEffectDefault) cardDefaultPalette.glow.toArgb() else glowArgb,
        syncEnabled = musicSyncEnabled,
        density = density.density,
        onClick = { onSelectEffect(effect) },
        onConfigureClick = { onConfigureEffect(effect) },
      )
    }
  }
}

@Composable
private fun EffectsHeaderCard(
  selectedEffect: VisualizerEffect,
  activeConfig: EffectConfiguration,
  isPlaying: Boolean,
  musicSyncEnabled: Boolean,
  activePalette: EdgeVisualPalette,
  displayMode: VisualizerDisplayMode,
  onToggleMusicSync: () -> Unit,
  onConfigureActive: () -> Unit,
  onOpenOverlaySettings: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Efecto activo: ${selectedEffect.displayName}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("effects_active_label"),
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text =
              if (isPlaying) "Motor musical inteligente en vivo • ${activeConfig.summaryLabel()}"
              else "12 efectos • ${activeConfig.summaryLabel()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onConfigureActive,
          modifier = Modifier.testTag("effects_configure_active_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = "Configurar características musicales de ${selectedEffect.displayName}",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MusicSyncToggleButton(
          enabled = musicSyncEnabled,
          activePalette = activePalette,
          onToggle = onToggleMusicSync,
          modifier = Modifier.weight(1f),
        )

        Surface(
          shape = RoundedCornerShape(14.dp),
          color =
            if (displayMode == VisualizerDisplayMode.OVERLAY)
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
          border =
            BorderStroke(
              width = 1.dp,
              color =
                if (displayMode == VisualizerDisplayMode.OVERLAY) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            ),
          modifier =
            Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.Button, onClick = onOpenOverlaySettings)
              .testTag("effects_overlay_mode_btn"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Layers,
              contentDescription = null,
              tint =
                if (displayMode == VisualizerDisplayMode.OVERLAY) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (displayMode == VisualizerDisplayMode.OVERLAY) "Superposición" else "Modo interno",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EffectPreviewCard(
  effect: VisualizerEffect,
  config: EffectConfiguration,
  lightingSettings: MusicVisualizationSettings,
  isSelected: Boolean,
  frameTickProvider: () -> Int,
  renderState: EffectRenderState,
  engine: EffectAnimationEngine,
  primaryColor: Color,
  primaryArgb: Int,
  secondaryArgb: Int,
  accentArgb: Int,
  glowArgb: Int,
  syncEnabled: Boolean,
  density: Float,
  onClick: () -> Unit,
  onConfigureClick: () -> Unit,
) {
  val borderColor by
    animateColorAsState(
      targetValue =
        if (isSelected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.outlineVariant,
      animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
      label = "effect_card_border",
    )
  val cardContainer by
    animateColorAsState(
      targetValue =
        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.surfaceContainer,
      animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
      label = "effect_card_bg",
    )

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = cardContainer,
    border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
    modifier =
      Modifier
        .fillMaxWidth()
        .semantics {
          selected = isSelected
          contentDescription =
            if (isSelected) "${effect.displayName}, seleccionado"
            else "${effect.displayName}, ${effect.subtitle}"
        }
        .clip(RoundedCornerShape(18.dp))
        .clickable(role = Role.RadioButton, onClick = onClick)
        .testTag("effect_card_${effect.name.lowercase()}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Unified live preview matching the EXACT continuous rounded frame renderer of the overlay
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(1.42f)
            .clip(RoundedCornerShape(14.dp))
            .background(
              Brush.verticalGradient(
                colors =
                  listOf(
                    MaterialTheme.colorScheme.surfaceContainerLowest,
                    MaterialTheme.colorScheme.surfaceContainerLow,
                  )
              )
            ),
      ) {
        Canvas(
          modifier = Modifier.fillMaxSize().testTag("effect_preview_${effect.name.lowercase()}"),
        ) {
          @Suppress("UNUSED_EXPRESSION")
          frameTickProvider()
          drawIntoCanvas { canvas ->
            EffectPreviewRenderer.draw(
              canvas = canvas.nativeCanvas,
              state = renderState,
              engine = engine,
              widthPx = size.width,
              heightPx = size.height,
              config = config,
              primaryArgb = primaryArgb,
              secondaryArgb = secondaryArgb,
              accentArgb = accentArgb,
              glowArgb = glowArgb,
              syncEnabled = syncEnabled,
              density = density,
              lightingSettings = lightingSettings,
            )
          }
        }

        // Effect number badge (01..12)
        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          ) {
            Text(
              text = effect.indexNumber.toString().padStart(2, '0'),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          if (effect.isNewEffect) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
            ) {
              Text(
                text = "Nuevo",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
              )
            }
          }
        }

        if (isSelected) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
          ) {
            Text(
              text = "Activo",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }

        // Subtle center label showing how many musical features drive this effect
        Text(
          text = config.summaryLabel(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
        )
      }

      // Name, subtitle, tune button, selection indicator
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 2.dp)) {
          Text(
            text = effect.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = effect.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onConfigureClick,
          modifier = Modifier.testTag("effect_tune_${effect.name.lowercase()}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = "Configurar ${effect.displayName}",
            tint = if (!config.isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
        Icon(
          imageVector =
            if (isSelected) Icons.Rounded.CheckCircle
            else Icons.Rounded.RadioButtonUnchecked,
          contentDescription = null,
          tint =
            if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
