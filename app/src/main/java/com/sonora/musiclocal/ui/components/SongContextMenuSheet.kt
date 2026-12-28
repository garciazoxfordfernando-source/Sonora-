package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.ui.util.formatAudioCodecLabel
import com.sonora.musiclocal.ui.util.formatDuration

/**
 * Song contextual menu bottom sheet styled with Sonora's active Material 3 theme.
 * Intentionally excludes favorite actions so favorites stay solely in the main library rows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongContextMenuSheet(
  song: Song,
  hasCustomAudioConfig: Boolean,
  deleteLabel: String,
  onPlayNow: () -> Unit,
  onPlayNext: () -> Unit,
  onAddToQueue: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onDelete: () -> Unit,
  onModifyAudio: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    SongContextMenuContent(
      song = song,
      hasCustomAudioConfig = hasCustomAudioConfig,
      deleteLabel = deleteLabel,
      onPlayNow = {
        onDismiss()
        onPlayNow()
      },
      onPlayNext = {
        onDismiss()
        onPlayNext()
      },
      onAddToQueue = {
        onDismiss()
        onAddToQueue()
      },
      onAddToPlaylist = {
        onDismiss()
        onAddToPlaylist()
      },
      onDelete = {
        onDismiss()
        onDelete()
      },
      onModifyAudio = {
        onDismiss()
        onModifyAudio()
      },
    )
  }
}

@Composable
fun SongContextMenuContent(
  song: Song,
  hasCustomAudioConfig: Boolean,
  deleteLabel: String,
  onPlayNow: () -> Unit,
  onPlayNext: () -> Unit,
  onAddToQueue: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onDelete: () -> Unit,
  onModifyAudio: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val formatLabel = formatAudioCodecLabel(song.mimeType, song.contentUri)
  val durationText = if (song.durationMs > 0L) formatDuration(song.durationMs) else ""
  val metadataLine =
    listOfNotNull(
      durationText.takeIf { it.isNotEmpty() },
      formatLabel.takeIf { it.isNotEmpty() },
    ).joinToString(" • ")

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
        .padding(bottom = 20.dp)
        .testTag("song_context_menu_sheet"),
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AlbumArtwork(
          artworkUri = song.albumArtUri,
          contentDescription = "Carátula de ${song.title}",
          modifier = Modifier.size(58.dp),
          shape = RoundedCornerShape(12.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = song.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = song.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (metadataLine.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = metadataLine,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              if (hasCustomAudioConfig) {
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                  Text(
                    text = "Audio ajustado",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    ContextMenuActionRow(
      icon = Icons.Rounded.PlayArrow,
      label = "Reproducir",
      tint = MaterialTheme.colorScheme.primary,
      onClick = onPlayNow,
      modifier = Modifier.testTag("context_menu_play"),
    )
    ContextMenuActionRow(
      icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
      label = "Reproducir a continuación",
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      onClick = onPlayNext,
      modifier = Modifier.testTag("context_menu_play_next"),
    )
    ContextMenuActionRow(
      icon = Icons.AutoMirrored.Rounded.QueueMusic,
      label = "Añadir a la cola",
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      onClick = onAddToQueue,
      modifier = Modifier.testTag("context_menu_add_queue"),
    )
    ContextMenuActionRow(
      icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
      label = "Agregar a la lista",
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      onClick = onAddToPlaylist,
      modifier = Modifier.testTag("context_menu_add_playlist"),
    )
    ContextMenuActionRow(
      icon = Icons.Rounded.DeleteOutline,
      label = deleteLabel,
      tint = MaterialTheme.colorScheme.error,
      onClick = onDelete,
      modifier = Modifier.testTag("context_menu_delete"),
    )

    Spacer(modifier = Modifier.height(10.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    Spacer(modifier = Modifier.height(14.dp))

    Button(
      onClick = onModifyAudio,
      shape = RoundedCornerShape(16.dp),
      colors =
        ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("context_menu_modify_audio"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Tune,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = "Modificar audio",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Composable
private fun ContextMenuActionRow(
  icon: ImageVector,
  label: String,
  tint: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.width(14.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Medium,
    )
  }
}
