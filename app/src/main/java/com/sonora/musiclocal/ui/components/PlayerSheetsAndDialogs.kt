package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.ui.util.formatDuration

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
  remainingMs: Long?,
  onStartTimer: (Int) -> Unit,
  onCancelTimer: () -> Unit,
  onDismiss: () -> Unit,
) {
  var customMinutes by remember { mutableStateOf("") }
  val presets = listOf(10, 15, 30, 45, 60, 90)

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Rounded.Timer, contentDescription = null) },
    title = { Text("Temporizador de apagado") },
    text = {
      Column {
        if (remainingMs != null && remainingMs > 0L) {
          Text(
            text = "Se pausará en ${formatDuration(remainingMs)}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 12.dp),
          )
        } else {
          Text(
            text = "Detener la reproducción automáticamente después de:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          presets.forEach { mins ->
            FilterChip(
              selected = false,
              onClick = {
                onStartTimer(mins)
                onDismiss()
              },
              label = { Text("$mins min") },
              modifier = Modifier.testTag("sleep_preset_$mins"),
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
          value = customMinutes,
          onValueChange = { input -> customMinutes = input.filter { it.isDigit() }.take(3) },
          label = { Text("Minutos personalizados") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth().testTag("sleep_custom_input"),
        )
      }
    },
    confirmButton = {
      val parsed = customMinutes.toIntOrNull()
      Button(
        onClick = {
          if (parsed != null && parsed > 0) {
            onStartTimer(parsed)
            onDismiss()
          } else {
            onDismiss()
          }
        },
        enabled = parsed != null && parsed > 0,
      ) {
        Text("Iniciar")
      }
    },
    dismissButton = {
      Row {
        if (remainingMs != null) {
          TextButton(
            onClick = {
              onCancelTimer()
              onDismiss()
            },
            modifier = Modifier.testTag("sleep_cancel_btn"),
          ) {
            Text("Desactivar")
          }
        }
        TextButton(onClick = onDismiss) { Text("Cerrar") }
      }
    },
  )
}

@Composable
fun ThemeSelectorDialog(
  currentMode: ThemeMode,
  onSelectMode: (ThemeMode) -> Unit,
  onDismiss: () -> Unit,
  dynamicUiEnabled: Boolean = false,
  onToggleDynamicUi: (Boolean) -> Unit = {},
) {
  val options = listOf(
    Triple(ThemeMode.SYSTEM, "Automático (sistema)", Icons.Rounded.BrightnessAuto),
    Triple(ThemeMode.LIGHT, "Tema claro", Icons.Rounded.LightMode),
    Triple(ThemeMode.DARK, "Tema oscuro", Icons.Rounded.DarkMode),
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Tema de apariencia") },
    text = {
      Column {
        options.forEach { (mode, label, icon) ->
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable {
                  onSelectMode(mode)
                  onDismiss()
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = currentMode == mode,
              onClick = {
                onSelectMode(mode)
                onDismiss()
              },
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
          }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 56.dp)
              .clickable { onToggleDynamicUi(!dynamicUiEnabled) }
              .padding(vertical = 4.dp)
              .testTag("dynamic_ui_toggle_row"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint =
                if (dynamicUiEnabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = stringResource(R.string.dynamic_ui_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = stringResource(R.string.dynamic_ui_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = dynamicUiEnabled,
            onCheckedChange = onToggleDynamicUi,
            modifier = Modifier.testTag("dynamic_ui_switch"),
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}

@Composable
fun CreatePlaylistDialog(
  initialName: String = "",
  title: String = "Nueva playlist",
  confirmLabel: String = "Crear",
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember { mutableStateOf(initialName) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Nombre de la playlist") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("playlist_name_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(name.trim())
          onDismiss()
        },
        enabled = name.isNotBlank(),
        modifier = Modifier.testTag("confirm_playlist_btn"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
  playlists: List<Playlist>,
  onSelectPlaylist: (Playlist) -> Unit,
  onCreatePlaylistClick: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Añadir a playlist", style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = onCreatePlaylistClick) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Nueva")
        }
      }

      if (playlists.isEmpty()) {
        Text(
          text = "Aún no tienes playlists. Crea una para empezar.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        )
      } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
          items(playlists, key = { it.id }) { playlist ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    onSelectPlaylist(playlist)
                    onDismiss()
                  }
                  .padding(horizontal = 20.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AlbumArtwork(
                artworkUri = playlist.coverUri,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(8.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = playlist.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "${playlist.songCount} canciones",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiddenSongsSheet(
  hideUnknownArtist: Boolean,
  hiddenSongs: List<Song>,
  allowedHiddenIds: Set<Long>,
  onToggleHideUnknownArtist: (Boolean) -> Unit,
  onSetSongAllowed: (Long, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.VisibilityOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = "Audios ocultos",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Sin artista, tonos, alarmas o notificaciones",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { onToggleHideUnknownArtist(!hideUnknownArtist) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Ocultar audios sin artista",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "No los muestra ni reproduce sin borrar archivos del teléfono",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = hideUnknownArtist,
          onCheckedChange = onToggleHideUnknownArtist,
          modifier = Modifier.testTag("hide_unknown_artist_switch"),
        )
      }

      HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

      if (hiddenSongs.isEmpty()) {
        Text(
          text = "No hay audios sin artista, tonos, alarmas ni notificaciones detectados.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
        )
      } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
          items(hiddenSongs, key = { it.id }) { song ->
            val isAllowed = song.id in allowedHiddenIds
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { onSetSongAllowed(song.id, !isAllowed) }
                  .padding(horizontal = 20.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              AlbumArtwork(
                artworkUri = song.albumArtUri,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(8.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                  text = song.title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text =
                    "${song.hiddenReasonLabel()} • ${song.folderName} • ${formatDuration(song.durationMs)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Column(horizontalAlignment = Alignment.End) {
                Switch(
                  checked = isAllowed,
                  onCheckedChange = { checked -> onSetSongAllowed(song.id, checked) },
                  modifier = Modifier.testTag("allow_hidden_switch_${song.id}"),
                )
                Text(
                  text = if (isAllowed) "Permitido" else "Oculto",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                    if (isAllowed) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}
