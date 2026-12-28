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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.OverlayPermissionStatus
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.ui.util.EdgeVisualPalette

data class OverlayStatusPresentation(
  val label: String,
  val detail: String,
  val icon: ImageVector,
)

fun overlayStatusPresentation(status: OverlayPermissionStatus): OverlayStatusPresentation =
  when (status) {
    OverlayPermissionStatus.NOT_GRANTED ->
      OverlayStatusPresentation(
        label = "Permiso no concedido",
        detail = "El modo interno funciona normalmente sin permisos especiales.",
        icon = Icons.Rounded.Security,
      )

    OverlayPermissionStatus.AWAITING_AUTHORIZATION ->
      OverlayStatusPresentation(
        label = "Esperando autorización",
        detail = "Activa «Mostrar sobre otras aplicaciones» para Sonora y vuelve aquí.",
        icon = Icons.Rounded.HourglassTop,
      )

    OverlayPermissionStatus.GRANTED ->
      OverlayStatusPresentation(
        label = "Permiso concedido",
        detail = "Puedes activar el modo superposición cuando quieras.",
        icon = Icons.Rounded.CheckCircle,
      )

    OverlayPermissionStatus.REVOKED ->
      OverlayStatusPresentation(
        label = "Permiso revocado",
        detail = "Android retiró el permiso de superposición. Sonora sigue en modo interno.",
        icon = Icons.Rounded.ErrorOutline,
      )

    OverlayPermissionStatus.ACTIVE ->
      OverlayStatusPresentation(
        label = "Superposición activa",
        detail = "Los bordes reaccionarán sobre otras apps mientras suene música en segundo plano.",
        icon = Icons.Rounded.Layers,
      )
  }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualizerSettingsSheet(
  displayMode: VisualizerDisplayMode,
  permissionStatus: OverlayPermissionStatus,
  musicSyncEnabled: Boolean,
  activeSyncPalette: EdgeVisualPalette,
  selectedEffect: VisualizerEffect = VisualizerEffect.EQUALIZER,
  onSelectMode: (VisualizerDisplayMode) -> Boolean,
  onToggleMusicSync: () -> Unit,
  onRequestOverlayPermission: () -> Unit,
  onReturnToInternal: () -> Unit,
  onOpenMusicVisualization: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showPermissionExplanation by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    VisualizerSettingsSheetContent(
      displayMode = displayMode,
      permissionStatus = permissionStatus,
      musicSyncEnabled = musicSyncEnabled,
      activeSyncPalette = activeSyncPalette,
      selectedEffect = selectedEffect,
      onSelectMode = { mode ->
        val switched = onSelectMode(mode)
        if (!switched && mode == VisualizerDisplayMode.OVERLAY) {
          showPermissionExplanation = true
        }
      },
      onToggleMusicSync = onToggleMusicSync,
      onClickGrantPermission = { showPermissionExplanation = true },
      onReturnToInternal = onReturnToInternal,
      onOpenMusicVisualization = {
        onDismiss()
        onOpenMusicVisualization()
      },
      onDismiss = onDismiss,
    )
  }

  if (showPermissionExplanation) {
    OverlayPermissionExplanationDialog(
      onConfirm = {
        showPermissionExplanation = false
        onRequestOverlayPermission()
      },
      onDismiss = { showPermissionExplanation = false },
    )
  }
}

@Composable
fun VisualizerSettingsSheetContent(
  displayMode: VisualizerDisplayMode,
  permissionStatus: OverlayPermissionStatus,
  musicSyncEnabled: Boolean,
  activeSyncPalette: EdgeVisualPalette,
  selectedEffect: VisualizerEffect = VisualizerEffect.EQUALIZER,
  onSelectMode: (VisualizerDisplayMode) -> Unit,
  onToggleMusicSync: () -> Unit,
  onClickGrantPermission: () -> Unit,
  onReturnToInternal: () -> Unit,
  onOpenMusicVisualization: () -> Unit = {},
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val hasPermission =
    permissionStatus == OverlayPermissionStatus.GRANTED ||
      permissionStatus == OverlayPermissionStatus.ACTIVE
  val overlaySwitchChecked =
    displayMode == VisualizerDisplayMode.OVERLAY && hasPermission
  val statusMeta = overlayStatusPresentation(permissionStatus)

  val statusContainerColor =
    when (permissionStatus) {
      OverlayPermissionStatus.ACTIVE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
      OverlayPermissionStatus.GRANTED -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
      OverlayPermissionStatus.AWAITING_AUTHORIZATION -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
      OverlayPermissionStatus.REVOKED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
      OverlayPermissionStatus.NOT_GRANTED -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
  val statusContentColor =
    when (permissionStatus) {
      OverlayPermissionStatus.ACTIVE -> MaterialTheme.colorScheme.onPrimaryContainer
      OverlayPermissionStatus.GRANTED -> MaterialTheme.colorScheme.onSecondaryContainer
      OverlayPermissionStatus.AWAITING_AUTHORIZATION -> MaterialTheme.colorScheme.onTertiaryContainer
      OverlayPermissionStatus.REVOKED -> MaterialTheme.colorScheme.onErrorContainer
      OverlayPermissionStatus.NOT_GRANTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Column(
    modifier =
      modifier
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
          imageVector = Icons.Rounded.Layers,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(26.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.overlay_settings_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
      ) {
        Text(
          text = stringResource(R.string.overlay_optional_badge),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }

    // Main description + active effect indicator + privacy note
    Text(
      text =
        "Elige si el efecto «${selectedEffect.displayName}» se muestra solo dentro de Sonora o también por encima de otras aplicaciones mientras escuchas música. Esta función es opcional y utiliza exclusivamente el audio interno de Sonora.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // Master switch
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Switch) {
              val next =
                if (overlaySwitchChecked) VisualizerDisplayMode.INTERNAL
                else VisualizerDisplayMode.OVERLAY
              onSelectMode(next)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("overlay_mode_switch_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = stringResource(R.string.overlay_settings_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (overlaySwitchChecked) "Visible sobre otras apps al reproducir"
              else "Efectos solo dentro de Sonora",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = overlaySwitchChecked,
          onCheckedChange = { checked ->
            onSelectMode(
              if (checked) VisualizerDisplayMode.OVERLAY else VisualizerDisplayMode.INTERNAL
            )
          },
          modifier = Modifier.testTag("overlay_mode_switch"),
        )
      }
    }

    // Two independent mode selector options
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      ModeOptionCard(
        title = "Modo interno",
        subtitle = "Predeterminado · Sin permisos especiales · Solo dentro de Sonora",
        icon = Icons.Rounded.PhoneAndroid,
        selected = !overlaySwitchChecked,
        onClick = { onSelectMode(VisualizerDisplayMode.INTERNAL) },
        testTag = "mode_option_internal",
      )
      ModeOptionCard(
        title = "Modo superposición",
        subtitle = "Opcional · Solo bordes y sin bloquear toques · Sobre otras apps",
        icon = Icons.Rounded.Layers,
        selected = overlaySwitchChecked,
        onClick = { onSelectMode(VisualizerDisplayMode.OVERLAY) },
        testTag = "mode_option_overlay",
      )
    }

    // Permission status indicator card (5 exact states)
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = statusContainerColor,
      modifier = Modifier.fillMaxWidth().testTag("overlay_permission_status_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = statusMeta.icon,
          contentDescription = null,
          tint = statusContentColor,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = statusMeta.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = statusContentColor,
            modifier = Modifier.testTag("overlay_permission_status_label"),
          )
          Text(
            text = statusMeta.detail,
            style = MaterialTheme.typography.bodySmall,
            color = statusContentColor.copy(alpha = 0.88f),
          )
        }
      }
    }

    // Action buttons
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (!hasPermission) {
        Button(
          onClick = onClickGrantPermission,
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("overlay_grant_permission_btn"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.overlay_grant_permission))
        }
      }

      OutlinedButton(
        onClick = onReturnToInternal,
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("overlay_return_internal_btn"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(text = stringResource(R.string.overlay_return_internal))
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Color sync quick control
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
        Text(
          text = stringResource(R.string.music_sync_title),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "Colores derivados de la portada actual",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      MusicSyncToggleButton(
        enabled = musicSyncEnabled,
        activePalette = activeSyncPalette,
        onToggle = onToggleMusicSync,
      )
    }

    OutlinedButton(
      onClick = onOpenMusicVisualization,
      shape = RoundedCornerShape(14.dp),
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("overlay_open_music_visualization_btn"),
    ) {
      Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text(text = stringResource(R.string.music_visualization_title))
    }

    // Close row
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
    ) {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp).testTag("overlay_settings_close_btn"),
      ) {
        Text("Cerrar")
      }
    }
  }
}

@Composable
private fun ModeOptionCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color =
      if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
      else MaterialTheme.colorScheme.surfaceContainer,
    border =
      BorderStroke(
        width = if (selected) 1.5.dp else 1.dp,
        color =
          if (selected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .clip(RoundedCornerShape(16.dp))
        .clickable(role = Role.RadioButton, onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint =
          if (selected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Icon(
        imageVector =
          if (selected) Icons.Rounded.RadioButtonChecked
          else Icons.Rounded.RadioButtonUnchecked,
        contentDescription = if (selected) "Seleccionado" else "No seleccionado",
        tint =
          if (selected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}

@Composable
fun OverlayPermissionExplanationDialog(
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Permiso de superposición",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text =
            "Para mostrar los efectos de borde encima de otras aplicaciones cuando Sonora pasa a segundo plano, Android requiere el permiso «Mostrar sobre otras aplicaciones».",
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          text =
            "• Solo se iluminan los 4 bordes (incluidas la barra de estado y la barra de navegación), sin cubrir el centro ni bloquear tus toques.\n• Usa únicamente el audio interno de Sonora (no usa micrófono ni otras apps).\n• Puedes volver al modo interno o revocar el permiso cuando quieras.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        modifier = Modifier.heightIn(min = 48.dp).testTag("overlay_dialog_open_settings_btn"),
      ) {
        Text("Ir a Ajustes")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp).testTag("overlay_dialog_cancel_btn"),
      ) {
        Text("Seguir en modo interno")
      }
    },
  )
}
