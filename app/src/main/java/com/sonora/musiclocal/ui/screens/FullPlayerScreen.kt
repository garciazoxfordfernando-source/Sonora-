package com.sonora.musiclocal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.RepeatMode
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.ui.components.AlbumArtwork
import com.sonora.musiclocal.ui.components.MusicSyncToggleButton
import com.sonora.musiclocal.ui.theme.SonoraMonoStyle
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.formatDuration

@Composable
fun FullPlayerScreen(
  playbackState: PlaybackState,
  isFavorite: Boolean,
  musicSyncEnabled: Boolean = false,
  activeSyncPalette: EdgeVisualPalette = EdgeVisualPalette.NormalEffect,
  onToggleMusicSync: () -> Unit = {},
  onCollapse: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrevious: () -> Unit,
  onToggleShuffle: () -> Unit,
  onCycleRepeat: () -> Unit,
  onToggleFavorite: (Long) -> Unit,
  onOpenQueue: () -> Unit,
  onOpenSleepTimer: () -> Unit,
  onOpenOverlaySettings: () -> Unit = {},
  onAddToPlaylist: (Song) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onCollapse() }

  val song = playbackState.currentSong ?: return
  val totalMs = playbackState.durationMs.coerceAtLeast(1L)

  var isDragging by remember { mutableStateOf(false) }
  var dragProgress by remember { mutableFloatStateOf(0f) }

  val sliderPosition =
    if (isDragging) dragProgress
    else (playbackState.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

  val displayPositionMs =
    if (isDragging) (dragProgress * totalMs).toLong() else playbackState.positionMs

  Box(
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
        .statusBarsPadding()
        .navigationBarsPadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .widthIn(max = 560.dp)
          .padding(horizontal = 24.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onCollapse,
          modifier = Modifier.testTag("collapse_player_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Minimizar reproductor",
            modifier = Modifier.size(32.dp),
          )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = "REPRODUCIENDO DESDE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = song.album,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        IconButton(
          onClick = { onAddToPlaylist(song) },
          modifier = Modifier.testTag("player_add_playlist_btn"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
            contentDescription = "Añadir a playlist",
          )
        }
      }

      // Artwork
      AlbumArtwork(
        artworkUri = song.albumArtUri,
        contentDescription = "Carátula de ${song.title}",
        modifier =
          Modifier
            .fillMaxWidth(0.86f)
            .aspectRatio(1f)
            .shadow(20.dp, RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
      )

      // Title, artist, favorite
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = song.title,
              style = MaterialTheme.typography.headlineMedium,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              modifier = Modifier.basicMarquee(),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = song.artist,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          IconButton(
            onClick = { onToggleFavorite(song.id) },
            modifier = Modifier.testTag("player_favorite_btn"),
          ) {
            Icon(
              imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
              contentDescription = if (isFavorite) "Quitar de favoritas" else "Marcar favorita",
              tint =
                if (isFavorite) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(28.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Seek bar
        Slider(
          value = sliderPosition,
          onValueChange = { value ->
            isDragging = true
            dragProgress = value
          },
          onValueChangeFinished = {
            onSeekTo((dragProgress * totalMs).toLong())
            isDragging = false
          },
          modifier = Modifier.fillMaxWidth().testTag("player_seek_slider"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = formatDuration(displayPositionMs),
            style = SonoraMonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = formatDuration(playbackState.durationMs),
            style = SonoraMonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Main transport controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onToggleShuffle,
          modifier = Modifier.testTag("player_shuffle_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Shuffle,
            contentDescription = "Modo aleatorio",
            tint =
              if (playbackState.shuffleEnabled) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        IconButton(
          onClick = onSkipPrevious,
          modifier = Modifier.size(56.dp).testTag("player_prev_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipPrevious,
            contentDescription = "Anterior",
            modifier = Modifier.size(36.dp),
          )
        }

        FilledIconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.size(72.dp).testTag("player_play_pause_btn"),
          shape = CircleShape,
          colors =
            IconButtonDefaults.filledIconButtonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
          Icon(
            imageVector =
              if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (playbackState.isPlaying) "Pausar" else "Reproducir",
            modifier = Modifier.size(38.dp),
          )
        }

        IconButton(
          onClick = onSkipNext,
          modifier = Modifier.size(56.dp).testTag("player_next_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Siguiente",
            modifier = Modifier.size(36.dp),
          )
        }

        IconButton(
          onClick = onCycleRepeat,
          modifier = Modifier.testTag("player_repeat_btn"),
        ) {
          Icon(
            imageVector =
              if (playbackState.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne
              else Icons.Rounded.Repeat,
            contentDescription = "Modo repetir",
            tint =
              if (playbackState.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Utility actions: Sleep timer, Queue, Sync
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onOpenSleepTimer,
            modifier = Modifier.testTag("player_timer_btn"),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = "Temporizador",
                tint =
                  if (playbackState.sleepTimerRemainingMs != null) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          if (playbackState.sleepTimerRemainingMs != null) {
            Text(
              text = formatDuration(playbackState.sleepTimerRemainingMs),
              style = SonoraMonoStyle,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          IconButton(
            onClick = onOpenQueue,
            modifier = Modifier.testTag("player_queue_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Cola")
          }

          IconButton(
            onClick = onOpenOverlaySettings,
            modifier = Modifier.testTag("player_overlay_settings_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Layers,
              contentDescription = "Superposición de efectos",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          MusicSyncToggleButton(
            enabled = musicSyncEnabled,
            activePalette = activeSyncPalette,
            compact = playbackState.sleepTimerRemainingMs != null,
            onToggle = onToggleMusicSync,
          )
        }
      }
    }
  }
}
