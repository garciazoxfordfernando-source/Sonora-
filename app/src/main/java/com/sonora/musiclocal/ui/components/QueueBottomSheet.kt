package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.sonora.musiclocal.domain.model.PlaybackState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
  playbackState: PlaybackState,
  onDismiss: () -> Unit,
  onJumpToIndex: (Int) -> Unit,
  onMoveItem: (Int, Int) -> Unit,
  onRemoveItem: (Int) -> Unit,
  onClearQueue: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val itemHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
  var draggedIndex by remember { mutableIntStateOf(-1) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(
            text = "Cola de reproducción",
            style = MaterialTheme.typography.titleLarge,
          )
          Text(
            text = "${playbackState.queue.size} canciones • Mantén pulsado para arrastrar",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (playbackState.queue.isNotEmpty()) {
          TextButton(
            onClick = {
              onClearQueue()
              onDismiss()
            },
            modifier = Modifier.testTag("clear_queue_btn"),
          ) {
            Icon(Icons.Rounded.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Vaciar")
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      if (playbackState.queue.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxWidth().height(140.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "La cola está vacía",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
          itemsIndexed(
            items = playbackState.queue,
            key = { index, song -> "${song.id}_$index" },
          ) { index, song ->
            val isCurrent = index == playbackState.currentIndex
            val isDragging = index == draggedIndex

            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .zIndex(if (isDragging) 1f else 0f)
                  .graphicsLayer {
                    translationY = if (isDragging) dragOffsetY else 0f
                    scaleX = if (isDragging) 1.02f else 1f
                    scaleY = if (isDragging) 1.02f else 1f
                  }
                  .padding(vertical = 2.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(
                    when {
                      isDragging -> MaterialTheme.colorScheme.surfaceContainerHigh
                      isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                      else -> Color.Transparent
                    }
                  )
                  .clickable { onJumpToIndex(index) }
                  .pointerInput(playbackState.queue.size, index) {
                    detectDragGesturesAfterLongPress(
                      onDragStart = {
                        draggedIndex = index
                        dragOffsetY = 0f
                      },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetY += dragAmount.y
                        val targetOffset = (dragOffsetY / itemHeightPx).toInt()
                        if (targetOffset != 0) {
                          val targetIdx =
                            (draggedIndex + targetOffset).coerceIn(0, playbackState.queue.lastIndex)
                          if (targetIdx != draggedIndex) {
                            onMoveItem(draggedIndex, targetIdx)
                            draggedIndex = targetIdx
                            dragOffsetY -= targetOffset * itemHeightPx
                          }
                        }
                      },
                      onDragEnd = {
                        draggedIndex = -1
                        dragOffsetY = 0f
                      },
                      onDragCancel = {
                        draggedIndex = -1
                        dragOffsetY = 0f
                      },
                    )
                  }
                  .padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Arrastrar canción",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp).size(20.dp),
              )

              AlbumArtwork(
                artworkUri = song.albumArtUri,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(8.dp),
              )

              Spacer(modifier = Modifier.width(10.dp))

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = song.title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                  color =
                    if (isCurrent) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = song.artist,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              if (isCurrent) {
                Icon(
                  imageVector = Icons.Rounded.GraphicEq,
                  contentDescription = "Sonando",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp).padding(end = 4.dp),
                )
              }

              if (index > 0) {
                IconButton(
                  onClick = { onMoveItem(index, index - 1) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "Subir en cola",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              if (index < playbackState.queue.lastIndex) {
                IconButton(
                  onClick = { onMoveItem(index, index + 1) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "Bajar en cola",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              IconButton(
                onClick = { onRemoveItem(index) },
                modifier = Modifier.testTag("remove_queue_btn_$index"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Quitar de la cola",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}
