package com.sonora.musiclocal.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.player.video.VideoColorSyncMath
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.EffectPreviewRenderer
import com.sonora.musiclocal.ui.components.EffectRenderState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicVisualizationSettingsScreen(
  settings: MusicVisualizationSettings,
  isPlaying: Boolean,
  isInspectingVideo: Boolean,
  videoError: String?,
  videoColorPalette: EdgeVisualPalette?,
  effectConfigurations: Map<VisualizerEffect, EffectConfiguration>,
  onUpdateSettings: ((MusicVisualizationSettings) -> MusicVisualizationSettings) -> Unit,
  onResetDefaults: () -> Unit,
  onPickVideo: () -> Unit,
  onDismissVideoError: () -> Unit,
  onReadFeatures: (MusicalFeatureState) -> Unit,
  onBack: () -> Unit,
  selectedEffect: VisualizerEffect = VisualizerEffect.EQUALIZER_3D,
  onSelectEffect: (VisualizerEffect) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  var previewEffect by remember(selectedEffect) { mutableStateOf(selectedEffect) }
  val engine = remember { EffectAnimationEngine().apply { setEffect(previewEffect, snapImmediately = true) } }
  val renderState = remember { EffectRenderState() }
  val frameTick = remember { mutableIntStateOf(0) }
  val latestSettings by rememberUpdatedState(settings)
  val latestPlaying by rememberUpdatedState(isPlaying)
  val latestConfig by rememberUpdatedState(
    effectConfigurations[previewEffect] ?: EffectConfiguration.defaultFor(previewEffect)
  )
  val density = LocalDensity.current

  LaunchedEffect(previewEffect) {
    engine.setEffect(previewEffect, snapImmediately = false)
  }

  LaunchedEffect(Unit) {
    var lastNanos = 0L
    while (true) {
      withFrameNanos { nanos ->
        val dt =
          if (lastNanos == 0L) 1f / 60f
          else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
        lastNanos = nanos
        engine.step(
          dtSecRaw = dt,
          isPlaying = latestPlaying,
          config = latestConfig,
          readRawFeatures = if (latestPlaying) onReadFeatures else null,
          isPreviewFallbackWhenPaused = true,
          lightingSettings = latestSettings,
          hasAudioSession = true,
        )
        frameTick.intValue++
      }
    }
  }

  val basePalette = EdgeVisualPalette.defaultForEffect(previewEffect)
  val effectivePalette =
    if (settings.videoColorSyncEnabled && videoColorPalette != null) {
      VideoColorSyncMath.blendPalette(
        originalPalette = basePalette,
        videoPalette = videoColorPalette,
        adaptationIntensity = settings.colorAdaptationIntensity,
      )
    } else {
      basePalette
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.music_visualization_title),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("mv_settings_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Volver",
            )
          }
        },
        actions = {
          IconButton(
            onClick = onResetDefaults,
            modifier = Modifier.testTag("mv_settings_reset_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.RestartAlt,
              contentDescription = "Restaurar valores predeterminados",
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .navigationBarsPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Live enhanced lighting preview card
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(2.05f)
            .clip(RoundedCornerShape(20.dp))
            .background(
              Brush.verticalGradient(
                colors = listOf(Color(0xFF0A0614), Color(0xFF130B24))
              )
            ),
      ) {
        Canvas(modifier = Modifier.fillMaxSize().testTag("mv_settings_live_preview")) {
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
              primaryArgb = effectivePalette.primary.toArgb(),
              secondaryArgb = effectivePalette.secondary.toArgb(),
              accentArgb = effectivePalette.accent.toArgb(),
              glowArgb = effectivePalette.glow.toArgb(),
              syncEnabled = settings.videoColorSyncEnabled && videoColorPalette != null,
              density = density.density,
              lightingSettings = latestSettings,
            )
          }
        }
        Column(
          modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = previewEffect.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
          )
          Text(
            text =
              if (settings.reactiveLightingEnabled) "Iluminación reactiva activa"
              else "Iluminación reactiva en pausa",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
          )
        }
      }

      Text(
        text = "Efecto visual para vídeos musicales (12 efectos)",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().testTag("mv_effects_selector"),
      ) {
        VisualizerEffect.entries.forEach { fx ->
          val selected = previewEffect == fx
          FilterChip(
            selected = selected,
            onClick = {
              previewEffect = fx
              onSelectEffect(fx)
            },
            label = {
              Text(
                text = if (fx.isNewEffect) "${fx.displayName} • Nuevo" else fx.displayName,
                maxLines = 1,
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("mv_preview_chip_${fx.name.lowercase()}"),
          )
        }
      }

      // 7.1 Vídeos musicales
      SectionHeader(icon = Icons.Rounded.Movie, title = "Vídeos musicales")
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SettingsToggleRow(
            title = "Vídeos musicales",
            subtitle = "Activar compatibilidad con vídeos musicales locales.",
            checked = settings.musicVideosEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(musicVideosEnabled = enabled) }
            },
            testTag = "mv_switch_music_videos",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsToggleRow(
            title = "Reconocimiento musical",
            subtitle = "Clasifica localmente por metadatos y pista de audio. Sin Internet.",
            checked = settings.musicRecognitionEnabled,
            enabled = settings.musicVideosEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(musicRecognitionEnabled = enabled) }
            },
            testTag = "mv_switch_music_recognition",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsToggleRow(
            title = "Confirmación manual si es ambiguo",
            subtitle = "Los vídeos con evidencia insuficiente quedan pendientes para tu revisión.",
            checked = settings.manualClassificationConfirmEnabled,
            enabled = settings.musicVideosEnabled && settings.musicRecognitionEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(manualClassificationConfirmEnabled = enabled) }
            },
            testTag = "mv_switch_manual_confirm",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsToggleRow(
            title = "Permitir reproducción compatible",
            subtitle = "Reproduce el vídeo usando el único motor interno ExoPlayer de Sonora.",
            checked = settings.allowCompatibleVideoPlayback,
            enabled = settings.musicVideosEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(allowCompatibleVideoPlayback = enabled) }
            },
            testTag = "mv_switch_compatible_playback",
          )

          if (videoError != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.errorContainer,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { onDismissVideoError() }
                  .testTag("mv_video_error_banner"),
            ) {
              Text(
                text = videoError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(4.dp))
          Button(
            onClick = onPickVideo,
            enabled = settings.musicVideosEnabled && settings.allowCompatibleVideoPlayback && !isInspectingVideo,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("mv_pick_video_btn"),
          ) {
            if (isInspectingVideo) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Analizando vídeo local…")
            } else {
              Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Elegir vídeo local")
            }
          }
        }
      }

      // 7.2 Audio Reactive Lighting
      SectionHeader(icon = Icons.Rounded.Equalizer, title = "Audio Reactive Lighting")
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SettingsToggleRow(
            title = "Iluminación reactiva al audio",
            subtitle = "Compatible con los 12 efectos (pilares 3D Equalizer, Neon Grid, Aurora Flow y clásicos).",
            checked = settings.reactiveLightingEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(reactiveLightingEnabled = enabled) }
            },
            testTag = "mv_switch_reactive_lighting",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsToggleRow(
            title = "Respuesta a graves",
            subtitle = "Sub-graves y bombos iluminan las barras bajas.",
            checked = settings.bassResponseEnabled,
            enabled = settings.reactiveLightingEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(bassResponseEnabled = enabled) }
            },
            testTag = "mv_switch_bass_response",
          )
          SettingsToggleRow(
            title = "Respuesta a medios",
            subtitle = "Voces, guitarras e instrumentos centrales.",
            checked = settings.midResponseEnabled,
            enabled = settings.reactiveLightingEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(midResponseEnabled = enabled) }
            },
            testTag = "mv_switch_mid_response",
          )
          SettingsToggleRow(
            title = "Respuesta a agudos",
            subtitle = "Platillos, brillo y armónicos altos.",
            checked = settings.highResponseEnabled,
            enabled = settings.reactiveLightingEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(highResponseEnabled = enabled) }
            },
            testTag = "mv_switch_high_response",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsSliderRow(
            label = "Intensidad",
            valueText = "${(settings.lightingIntensity * 100f).roundToInt()}%",
            value = settings.lightingIntensity,
            range = MusicVisualizationSettings.MIN_INTENSITY..MusicVisualizationSettings.MAX_INTENSITY,
            enabled = settings.reactiveLightingEnabled,
            onValueChange = { value ->
              onUpdateSettings { it.copy(lightingIntensity = value) }
            },
            testTag = "mv_slider_lighting_intensity",
          )
          SettingsSliderRow(
            label = "Suavizado",
            valueText = "${(settings.lightingSmoothing * 100f).roundToInt()}%",
            value = settings.lightingSmoothing,
            range = MusicVisualizationSettings.MIN_SMOOTHING..MusicVisualizationSettings.MAX_SMOOTHING,
            enabled = settings.reactiveLightingEnabled,
            onValueChange = { value ->
              onUpdateSettings { it.copy(lightingSmoothing = value) }
            },
            testTag = "mv_slider_lighting_smoothing",
          )
        }
      }

      // 7.3 Video Color Sync
      SectionHeader(icon = Icons.Rounded.ColorLens, title = "Video Color Sync")
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SettingsToggleRow(
            title = "Sincronizar colores con el vídeo",
            subtitle = "Independiente de Audio Reactive Lighting. Desactivarlo restaura los colores originales.",
            checked = settings.videoColorSyncEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(videoColorSyncEnabled = enabled) }
            },
            testTag = "mv_switch_video_color_sync",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          SettingsSliderRow(
            label = "Velocidad de actualización",
            valueText = "${(settings.colorUpdateSpeed * 100f).roundToInt()}%",
            value = settings.colorUpdateSpeed,
            range = MusicVisualizationSettings.MIN_COLOR_SPEED..MusicVisualizationSettings.MAX_COLOR_SPEED,
            enabled = settings.videoColorSyncEnabled,
            onValueChange = { value ->
              onUpdateSettings { it.copy(colorUpdateSpeed = value) }
            },
            testTag = "mv_slider_color_speed",
          )
          SettingsSliderRow(
            label = "Suavidad de transición",
            valueText = "${(settings.colorTransitionSmoothness * 100f).roundToInt()}%",
            value = settings.colorTransitionSmoothness,
            range = MusicVisualizationSettings.MIN_COLOR_SMOOTHNESS..MusicVisualizationSettings.MAX_COLOR_SMOOTHNESS,
            enabled = settings.videoColorSyncEnabled,
            onValueChange = { value ->
              onUpdateSettings { it.copy(colorTransitionSmoothness = value) }
            },
            testTag = "mv_slider_color_smoothness",
          )
          SettingsSliderRow(
            label = "Intensidad de adaptación",
            valueText = "${(settings.colorAdaptationIntensity * 100f).roundToInt()}%",
            value = settings.colorAdaptationIntensity,
            range = MusicVisualizationSettings.MIN_COLOR_ADAPTATION..MusicVisualizationSettings.MAX_COLOR_ADAPTATION,
            enabled = settings.videoColorSyncEnabled,
            onValueChange = { value ->
              onUpdateSettings { it.copy(colorAdaptationIntensity = value) }
            },
            testTag = "mv_slider_color_adaptation",
          )
        }
      }

      // 7.4 Efectos adicionales
      SectionHeader(icon = Icons.Rounded.AutoAwesome, title = "Efectos adicionales")
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "La iluminación de las barras 3D permanece activa cuando Audio Reactive Lighting está encendido. Estos elementos son opcionales:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          SettingsToggleRow(
            title = "Brillo del fondo",
            subtitle = "Halo ambiental suave detrás de los bordes.",
            checked = settings.backgroundGlowEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(backgroundGlowEnabled = enabled) }
            },
            testTag = "mv_switch_background_glow",
          )
          SettingsToggleRow(
            title = "Iluminación de bordes",
            subtitle = "Línea luminosa perimetral reactiva.",
            checked = settings.borderLightingEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(borderLightingEnabled = enabled) }
            },
            testTag = "mv_switch_border_lighting",
          )
          SettingsToggleRow(
            title = "Partículas luminosas",
            subtitle = "Destellos suaves en picos de energía.",
            checked = settings.particlesEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(particlesEnabled = enabled) }
            },
            testTag = "mv_switch_particles",
          )
          SettingsToggleRow(
            title = "Reflejos",
            subtitle = "Brillo inferior especular en pilares 3D y base.",
            checked = settings.reflectionsEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(reflectionsEnabled = enabled) }
            },
            testTag = "mv_switch_reflections",
          )
          SettingsToggleRow(
            title = "Elementos decorativos",
            subtitle = "Detalles sutiles de profundidad y acentos.",
            checked = settings.decorativeElementsEnabled,
            onCheckedChange = { enabled ->
              onUpdateSettings { it.copy(decorativeElementsEnabled = enabled) }
            },
            testTag = "mv_switch_decorative_elements",
          )
        }
      }
    }
  }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(top = 4.dp, start = 2.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(20.dp),
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun SettingsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  enabled: Boolean = true,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val contentAlpha = if (enabled) 1f else 0.45f
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
        .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
      )
    }
    Switch(
      checked = checked,
      enabled = enabled,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun SettingsSliderRow(
  label: String,
  valueText: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  enabled: Boolean = true,
  onValueChange: (Float) -> Unit,
  testTag: String,
) {
  val alpha = if (enabled) 1f else 0.45f
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
        )
      }
      Text(
        text = valueText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
      )
    }
    Slider(
      value = value,
      enabled = enabled,
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.fillMaxWidth().testTag(testTag),
    )
  }
}
