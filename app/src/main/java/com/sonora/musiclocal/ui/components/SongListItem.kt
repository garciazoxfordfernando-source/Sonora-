package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.ui.theme.SonoraMonoStyle
import com.sonora.musiclocal.ui.util.formatDuration

@Composable
fun SongListItem(
  song: Song,
  isCurrent: Boolean,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onOpenMenu: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rowBg =
    if (isCurrent) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      Color.Transparent
    }

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 2.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(rowBg)
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 8.dp)
        .testTag("song_item_${song.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(contentAlignment = Alignment.Center) {
      AlbumArtwork(
        artworkUri = song.albumArtUri,
        contentDescription = "Carátula de ${song.album}",
        modifier = Modifier.size(52.dp),
        shape = RoundedCornerShape(10.dp),
      )
      if (isCurrent) {
        Box(
          modifier =
            Modifier
              .size(52.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = "Reproduciendo",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
          )
        }
      } else if (song.isVideo) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
          modifier =
            Modifier
              .align(Alignment.BottomEnd)
              .padding(3.dp)
              .testTag("song_video_badge_${song.id}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Movie,
            contentDescription = "Vídeo musical",
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(2.dp).size(12.dp),
          )
        }
      }
    }

    Spacer(modifier = Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = song.title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
        color =
          if (isCurrent) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "${song.artist} • ${song.album}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Text(
          text = "  ${formatDuration(song.durationMs)}",
          style = SonoraMonoStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
      }
    }

    IconButton(
      onClick = onToggleFavorite,
      modifier = Modifier.testTag("favorite_btn_${song.id}"),
    ) {
      Icon(
        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        contentDescription = if (isFavorite) "Quitar de favoritas" else "Marcar como favorita",
        tint =
          if (isFavorite) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    IconButton(
      onClick = onOpenMenu,
      modifier = Modifier.testTag("song_menu_btn_${song.id}"),
    ) {
      Icon(
        imageVector = Icons.Rounded.MoreVert,
        contentDescription = "Opciones de canción",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
