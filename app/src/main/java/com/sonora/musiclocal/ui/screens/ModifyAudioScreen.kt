package com.sonora.musiclocal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.ui.components.AlbumArtwork
import com.sonora.musiclocal.ui.theme.SonoraMonoStyle
import com.sonora.musiclocal.ui.util.formatAudioCodecLabel
import com.sonora.musiclocal.ui.util.formatDuration
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ModifyAudioScreen(
  song: Song,
  amplificationLevel: Int,
  distortionEnabled: Boolean,
  distortionIntensity: Int,
  hasSavedConfig: Boolean,
  playbackState: PlaybackState,
  onAmplificationChange: (Int) -> Unit,
  onDistortionEnabledChange: (Boolean) -> Unit,
  onDistortionIntensityChange: (Int) -> Unit,
  onTogglePlaySong: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onResetDefaults: () -> Unit,
  onSave: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  val isThisSongActive = playbackState.currentSong?.id == song.id
  val isThisSongPlaying = isThisSongActive && playbackState.isPlaying
  val totalMs =
    if (isThisSongActive && playbackState.durationMs > 0L) playbackState.durationMs
    else song.durationMs.coerceAtLeast(1L)
  val rawPosMs = if (isThisSongActive) playbackState.positionMs else 0L

  var isDraggingSeek by remember(song.id) { mutableStateOf(false) }
  var dragProgress by remember(song.id) { mutableFloatStateOf(0f) }

  val sliderProgress =
    if (isDraggingSeek) dragProgress
    else (rawPosMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
  val displayedPosMs = if (isDraggingSeek) (dragProgress * totalMs).toLong() else rawPosMs

  val formatLabel = formatAudioCodecLabel(song.mimeType, song.contentUri)
  val durationText = formatDuration(song.durationMs)
  val metaSubtitle =
    listOfNotNull(durationText, formatLabel.takeIf { it.isNotEmpty() }).joinToString(" • ")

  val gainDb = SongAudioConfig.levelToDb(amplificationLevel)
  val linearGain = SongAudioConfig.levelToLinearGain(amplificationLevel)
  val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

  Scaffold(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors =
              listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surfaceContainer,
              )
          )
        )
        .testTag("modify_audio_screen"),
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        modifier = Modifier.statusBarsPadding(),
        title = {
          Text(
            text = "Modificar audio",
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("modify_audio_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Regresar",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
        },
        actions = {
          if (amplificationLevel != 0 || distortionEnabled) {
            TextButton(
              onClick = onResetDefaults,
              modifier = Modifier.testTag("modify_audio_reset_btn"),
            ) {
              Text("Restablecer", color = MaterialTheme.colorScheme.primary)
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
      )
    },
    bottomBar = {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 20.dp, vertical = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Button(
            onClick = onSave,
            shape = RoundedCornerShape(16.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            modifier =
              Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .heightIn(min = 52.dp)
                .testTag("modify_audio_save_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Save,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Guardar",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // 1. Selected song header card
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = cardBorder,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AlbumArtwork(
              artworkUri = song.albumArtUri,
              contentDescription = "Carátula de ${song.title}",
              modifier = Modifier.size(68.dp),
              shape = RoundedCornerShape(14.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("modify_audio_song_title"),
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(6.dp))
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = metaSubtitle,
                  style = SonoraMonoStyle,
                  color = MaterialTheme.colorScheme.primary,
                )
                val isHighlighted = hasSavedConfig || amplificationLevel != 0 || distortionEnabled
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color =
                    if (isHighlighted) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                  Text(
                    text =
                      if (hasSavedConfig) "Configuración propia"
                      else if (amplificationLevel != 0 || distortionEnabled) "Vista previa"
                      else "Predeterminado",
                    style = MaterialTheme.typography.labelSmall,
                    color =
                      if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }

        // 2. Embedded mini transport player & progress bar
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = cardBorder,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilledIconButton(
                onClick = onTogglePlaySong,
                shape = CircleShape,
                colors =
                  IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                  ),
                modifier = Modifier.size(52.dp).testTag("modify_audio_play_pause_btn"),
              ) {
                Icon(
                  imageVector =
                    if (isThisSongPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = if (isThisSongPlaying) "Pausar" else "Reproducir",
                  modifier = Modifier.size(30.dp),
                )
              }

              Spacer(modifier = Modifier.width(12.dp))

              Column(modifier = Modifier.weight(1f)) {
                Slider(
                  value = sliderProgress,
                  onValueChange = { value ->
                    if (isThisSongActive) {
                      isDraggingSeek = true
                      dragProgress = value
                    }
                  },
                  onValueChangeFinished = {
                    if (isThisSongActive) {
                      onSeekTo((dragProgress * totalMs).toLong())
                      isDraggingSeek = false
                    }
                  },
                  enabled = isThisSongActive,
                  modifier = Modifier.fillMaxWidth().testTag("modify_audio_seek_slider"),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = formatDuration(displayedPosMs),
                    style = SonoraMonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = formatDuration(totalMs),
                    style = SonoraMonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        // 3. Amplification control card
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = cardBorder,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                  Text(
                    text = "Amplificación",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text =
                      String.format(
                        Locale.US,
                        "+%.1f dB reales (%.1fx)",
                        gainDb,
                        linearGain,
                      ),
                    style = SonoraMonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
              ) {
                Text(
                  text = "Nivel $amplificationLevel",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier =
                    Modifier
                      .padding(horizontal = 10.dp, vertical = 6.dp)
                      .testTag("modify_audio_amp_value"),
                )
              }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Slider(
              value = amplificationLevel.toFloat(),
              onValueChange = { raw ->
                onAmplificationChange(
                  raw.roundToInt().coerceIn(
                    SongAudioConfig.MIN_AMPLIFICATION_LEVEL,
                    SongAudioConfig.MAX_AMPLIFICATION_LEVEL,
                  )
                )
              },
              valueRange =
                SongAudioConfig.MIN_AMPLIFICATION_LEVEL.toFloat()..
                  SongAudioConfig.MAX_AMPLIFICATION_LEVEL.toFloat(),
              modifier = Modifier.fillMaxWidth().testTag("modify_audio_amp_slider"),
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              SongAudioConfig.QUICK_AMPLIFICATION_LEVELS.forEach { presetLevel ->
                val selected = amplificationLevel == presetLevel
                FilterChip(
                  selected = selected,
                  onClick = { onAmplificationChange(presetLevel) },
                  label = { Text("$presetLevel") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = MaterialTheme.colorScheme.primary,
                      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                      containerColor = MaterialTheme.colorScheme.surfaceContainer,
                      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                  modifier = Modifier.testTag("modify_audio_amp_chip_$presetLevel"),
                )
              }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  if (distortionEnabled) {
                    "Escala 0–100 (0 a +36.0 dB en procesador PCM). Aplicada antes de la distorsión."
                  } else {
                    "Escala 0–100 (0 a +36.0 dB en procesador PCM) con limitador de envolvente para evitar clipping involuntario."
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // 4. Optional distortion card
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = cardBorder,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Bolt,
                  contentDescription = null,
                  tint =
                    if (distortionEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                  Text(
                    text = "Distorsión",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = "Saturación en tiempo real sin modificar el archivo original",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              Switch(
                checked = distortionEnabled,
                onCheckedChange = onDistortionEnabledChange,
                modifier = Modifier.testTag("modify_audio_distortion_switch"),
              )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Rounded.GraphicEq,
                  contentDescription = null,
                  tint =
                    if (distortionEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Intensidad de distorsión",
                  style = MaterialTheme.typography.labelLarge,
                  color =
                    if (distortionEnabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = "$distortionIntensity%",
                style = SonoraMonoStyle,
                color =
                  if (distortionEnabled) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            Slider(
              value = distortionIntensity.toFloat(),
              onValueChange = { raw ->
                onDistortionIntensityChange(
                  raw.roundToInt().coerceIn(
                    SongAudioConfig.MIN_DISTORTION_INTENSITY,
                    SongAudioConfig.MAX_DISTORTION_INTENSITY,
                  )
                )
              },
              valueRange =
                SongAudioConfig.MIN_DISTORTION_INTENSITY.toFloat()..
                  SongAudioConfig.MAX_DISTORTION_INTENSITY.toFloat(),
              enabled = distortionEnabled,
              modifier =
                Modifier.fillMaxWidth().testTag("modify_audio_distortion_intensity_slider"),
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))
      }
    }
  }
}
