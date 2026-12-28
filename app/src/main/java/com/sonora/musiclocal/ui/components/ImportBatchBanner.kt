package com.sonora.musiclocal.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.ImportBatchState
import com.sonora.musiclocal.domain.model.ImportItemStatus

@Composable
fun ImportBatchBanner(
  state: ImportBatchState,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!state.isRunning && state.items.isEmpty() && state.label.isBlank()) return

  var expanded by remember(state.isRunning) { mutableStateOf(state.isRunning) }
  val progress =
    if (state.totalCount > 0) (state.completedCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    else 0f

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.fillMaxWidth().testTag("import_batch_banner"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (state.isRunning) {
          CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
          )
        } else if (state.errorCount > 0 && state.importedCount == 0) {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
          )
        } else {
          Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = state.label.ifBlank { "Procesando archivos…" },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              "${state.completedCount}/${state.totalCount} • " +
                "${state.importedCount} nuevos" +
                (if (state.duplicatesSkipped > 0) " • ${state.duplicatesSkipped} dup." else "") +
                (if (state.pendingReviewCount > 0) " • ${state.pendingReviewCount} pend." else "") +
                (if (state.errorCount > 0) " • ${state.errorCount} err." else ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (state.items.isNotEmpty()) {
          IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("import_batch_toggle_details"),
          ) {
            Icon(
              imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = if (expanded) "Ocultar detalles" else "Ver detalles",
            )
          }
        }
        if (!state.isRunning) {
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("import_batch_dismiss_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Cerrar resumen de importación",
            )
          }
        }
      }

      if (state.isRunning) {
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier.fillMaxWidth().height(4.dp),
        )
      }

      AnimatedVisibility(visible = expanded && state.items.isNotEmpty()) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          state.items.take(8).forEach { item ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
              )
              Text(
                text = item.status.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color =
                  when (item.status) {
                    ImportItemStatus.ERROR -> MaterialTheme.colorScheme.error
                    ImportItemStatus.IMPORTED -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                  },
              )
            }
          }
          if (state.items.size > 8) {
            Text(
              text = "… y ${state.items.size - 8} archivo(s) más",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
