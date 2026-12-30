package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.EffectFeaturePreset
import com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import kotlin.math.roundToInt

/**
 * Clean, uncluttered Material 3 bottom sheet for configuring an individual effect's musical
 * feature triggers, presets, intensity, glow level, and speed — backed by a live preview running
 * the exact same [EffectAnimationEngine] & [EffectPreviewRenderer] as the real overlay.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EffectConfigSheet(
  effect: VisualizerEffect,
  config: EffectConfiguration,
  isPlaying: Boolean,
  syncEnabled: Boolean,
  activePalette: EdgeVisualPalette,
  lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  onToggleFeature: (MusicalFeature) -> Unit,
  onApplyPreset: (EffectFeaturePreset) -> Unit,
  onUpdateTuning: (intensity: Float?, glowLevel: Float?, speedMultiplier: Float?, verticalAnimationIntensity: Float?) -> Unit,
  onUpdateColorMode: (VisualizerColorMode) -> Unit = {},
  onUpdateEqualizer3DAnimationMode: (Equalizer3DAnimationMode) -> Unit = {},
  onResetDefaults: () -> Unit,
  onReadFeatures: (MusicalFeatureState) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    EffectConfigSheetContent(
      effect = effect,
      config = config,
      isPlaying = isPlaying,
      syncEnabled = syncEnabled,
      activePalette = activePalette,
      lightingSettings = lightingSettings,
      onToggleFeature = onToggleFeature,
      onApplyPreset = onApplyPreset,
      onUpdateTuning = onUpdateTuning,
      onUpdateColorMode = onUpdateColorMode,
      onUpdateEqualizer3DAnimationMode = onUpdateEqualizer3DAnimationMode,
      onResetDefaults = onResetDefaults,
      onReadFeatures = onReadFeatures,
      onDismiss = onDismiss,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectConfigSheetContent(
  effect: VisualizerEffect,
  config: EffectConfiguration,
  isPlaying: Boolean,
  syncEnabled: Boolean,
  activePalette: EdgeVisualPalette,
  lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  onToggleFeature: (MusicalFeature) -> Unit,
  onApplyPreset: (EffectFeaturePreset) -> Unit,
  onUpdateTuning: (intensity: Float?, glowLevel: Float?, speedMultiplier: Float?, verticalAnimationIntensity: Float?) -> Unit,
  onUpdateColorMode: (VisualizerColorMode) -> Unit = {},
  onUpdateEqualizer3DAnimationMode: (Equalizer3DAnimationMode) -> Unit = {},
  onResetDefaults: () -> Unit,
  onReadFeatures: (MusicalFeatureState) -> Unit,
  onDismiss: () -> Unit,
) {
  val engine = remember(effect) { EffectAnimationEngine().apply { setEffect(effect, snapImmediately = true) } }
  val renderState = remember { EffectRenderState() }
  val frameTick = remember { mutableIntStateOf(0) }
  val latestConfig by rememberUpdatedState(config)
  val latestLightingSettings by rememberUpdatedState(lightingSettings)
  val latestPlaying by rememberUpdatedState(isPlaying)
  val isRainbowMode = config.colorMode == VisualizerColorMode.MUSICAL_RAINBOW
  val effectivePalette =
    if (syncEnabled || isRainbowMode) activePalette else EdgeVisualPalette.defaultForEffect(effect)
  val latestSourcePalette by rememberUpdatedState(effectivePalette)
  val density = LocalDensity.current

  LaunchedEffect(effect) {
    var lastNanos = 0L
    while (true) {
      withFrameNanos { nanos ->
        val dt =
          if (lastNanos == 0L) 1f / 60f
          else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
        lastNanos = nanos
        engine.setSourcePalette(latestSourcePalette)
        engine.step(
          dtSecRaw = dt,
          isPlaying = latestPlaying,
          config = latestConfig,
          readRawFeatures = onReadFeatures,
          isPreviewFallbackWhenPaused = true,
          lightingSettings = latestLightingSettings,
          hasAudioSession = true,
        )
        frameTick.intValue++
      }
    }
  }

  val pArgb = effectivePalette.primary.toArgb()
  val sArgb = effectivePalette.secondary.toArgb()
  val aArgb = effectivePalette.accent.toArgb()
  val gArgb = effectivePalette.glow.toArgb()
  val activePreset = config.preset

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = "Configurar ${effect.displayName}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = config.summaryLabel(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // Live unified preview frame matching the exact real overlay renderer
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(2.05f)
          .clip(RoundedCornerShape(18.dp))
          .background(
            Brush.verticalGradient(
              colors =
                listOf(
                  MaterialTheme.colorScheme.surfaceContainerLowest,
                  MaterialTheme.colorScheme.surfaceContainer,
                )
            )
          ),
    ) {
      Canvas(modifier = Modifier.fillMaxSize().testTag("effect_config_live_preview")) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick.intValue
        drawIntoCanvas { canvas ->
          EffectPreviewRenderer.draw(
            canvas = canvas.nativeCanvas,
            state = renderState,
            engine = engine,
            widthPx = size.width,
            heightPx = size.height,
            config = latestConfig,
            primaryArgb = pArgb,
            secondaryArgb = sArgb,
            accentArgb = aArgb,
            glowArgb = gArgb,
            syncEnabled = syncEnabled,
            density = density.density,
            lightingSettings = latestLightingSettings,
          )
        }
      }
      Column(
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = if (isPlaying) "Respondiendo al audio interno" else "Vista previa del marco real",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
        )
        Text(
          text = "${config.activeFeatureCount()} de ${MusicalFeature.entries.size} características activas",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // Independent chromatic mode selector (shared across all 12 visualizers)
    Text(
      text = "Modo de color",
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      VisualizerColorMode.entries.forEach { mode ->
        val selected = config.colorMode == mode
        FilterChip(
          selected = selected,
          onClick = { onUpdateColorMode(mode) },
          label = {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = mode.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
              )
              if (mode == VisualizerColorMode.MUSICAL_RAINBOW) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                  activePalette.resolvedSwatches().take(5).forEach { swatch ->
                    Box(
                      modifier =
                        Modifier
                          .size(8.dp)
                          .clip(CircleShape)
                          .background(swatch),
                    )
                  }
                }
              }
            }
          },
          leadingIcon =
            if (selected) {
              { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else null,
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
          modifier = Modifier.heightIn(min = 48.dp).testTag("color_mode_chip_${mode.name.lowercase()}"),
        )
      }
    }

    // Independent animation mode selector exclusively for 3D Equalizer
    if (effect == VisualizerEffect.EQUALIZER_3D) {
      Text(
        text = "Modo de animación",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Equalizer3DAnimationMode.entries.forEach { mode ->
          val selected = config.equalizer3DAnimationMode == mode
          FilterChip(
            selected = selected,
            onClick = { onUpdateEqualizer3DAnimationMode(mode) },
            label = {
              Text(
                text = mode.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
              )
            },
            leadingIcon =
              if (selected) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("eq3d_anim_chip_${mode.name.lowercase()}"),
          )
        }
      }
    }

    // Quick combination presets
    Text(
      text = "Combinaciones rápidas",
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      EffectFeaturePreset.entries
        .filter { it != EffectFeaturePreset.CUSTOM }
        .forEach { preset ->
          val selected = activePreset == preset
          FilterChip(
            selected = selected,
            onClick = { onApplyPreset(preset) },
            label = {
              Text(
                text = preset.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
              )
            },
            leadingIcon =
              if (selected) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("preset_chip_${preset.name.lowercase()}"),
          )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Individual musical feature toggles (no mandatory features!)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Características musicales",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "Activa una, varias, todas o ninguna. Desactivar una elimina solo su influencia.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      MusicalFeature.entries.forEach { feature ->
        val enabled = config.isEnabled(feature)
        Surface(
          shape = RoundedCornerShape(14.dp),
          color =
            if (enabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.surfaceContainer,
          border =
            BorderStroke(
              width = 1.dp,
              color =
                if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 52.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(role = Role.Switch) { onToggleFeature(feature) }
              .testTag("feature_row_${feature.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
              Text(
                text = feature.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = feature.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
              )
            }
            Switch(
              checked = enabled,
              onCheckedChange = { onToggleFeature(feature) },
              modifier = Modifier.testTag("feature_switch_${feature.name.lowercase()}"),
            )
          }
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Visual tuning sliders
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Rounded.AutoAwesome,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = "Ajustes visuales",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

    TuningSliderRow(
      label = "Intensidad de respuesta",
      valueText = "${(config.intensity * 100f).roundToInt()}%",
      value = config.intensity,
      range = EffectConfiguration.MIN_INTENSITY..EffectConfiguration.MAX_INTENSITY,
      onValueChange = { onUpdateTuning(it, null, null, null) },
      testTag = "effect_intensity_slider",
    )
    TuningSliderRow(
      label = "Brillo neón",
      valueText = "${(config.glowLevel * 100f).roundToInt()}%",
      value = config.glowLevel,
      range = EffectConfiguration.MIN_GLOW_LEVEL..EffectConfiguration.MAX_GLOW_LEVEL,
      onValueChange = { onUpdateTuning(null, it, null, null) },
      testTag = "effect_glow_slider",
    )
    TuningSliderRow(
      label = "Velocidad de animación",
      valueText = "${(config.speedMultiplier * 100f).roundToInt()}%",
      value = config.speedMultiplier,
      range = EffectConfiguration.MIN_SPEED_MULTIPLIER..EffectConfiguration.MAX_SPEED_MULTIPLIER,
      onValueChange = { onUpdateTuning(null, null, it, null) },
      testTag = "effect_speed_slider",
    )

    if (effect == VisualizerEffect.EQUALIZER_3D) {
      val vertPct = (config.verticalAnimationIntensity * 100f).roundToInt().coerceIn(0, 100)
      val vertLabel =
        when {
          vertPct == 0 -> "0% · Estático"
          vertPct <= 25 -> "$vertPct% · Suave"
          vertPct <= 50 -> "$vertPct% · Moderado"
          vertPct <= 75 -> "$vertPct% · Pronunciado"
          else -> "$vertPct% · Completo"
        }
      TuningSliderRow(
        label = "Animación vertical de pilares",
        valueText = vertLabel,
        value = config.verticalAnimationIntensity.coerceIn(0f, 1f),
        range = EffectConfiguration.MIN_VERTICAL_ANIMATION_INTENSITY..EffectConfiguration.MAX_VERTICAL_ANIMATION_INTENSITY,
        onValueChange = { onUpdateTuning(null, null, null, it) },
        testTag = "effect_vertical_intensity_slider",
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        listOf(0, 25, 50, 75, 100).forEach { pct ->
          val targetVal = pct / 100f
          val isSelected = kotlin.math.abs(config.verticalAnimationIntensity - targetVal) < 0.03f
          FilterChip(
            selected = isSelected,
            onClick = { onUpdateTuning(null, null, null, targetVal) },
            label = { Text("$pct%", style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("vertical_preset_chip_$pct"),
          )
        }
      }
      Text(
        text = "En 0% los pilares mantienen su estructura 3D sin movimiento vertical; el análisis, la iluminación reactiva y la redistribución dinámica continúan activos.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Spacer(modifier = Modifier.height(4.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = onResetDefaults,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("effect_reset_defaults_btn"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Restaurar")
      }
      Button(
        onClick = onDismiss,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("effect_config_done_btn"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text("Listo")
      }
    }
  }
}

@Composable
private fun TuningSliderRow(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = valueText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}
