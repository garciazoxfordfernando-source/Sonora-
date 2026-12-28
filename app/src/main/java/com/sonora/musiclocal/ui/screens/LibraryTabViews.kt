package com.sonora.musiclocal.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.Album
import com.sonora.musiclocal.domain.model.Artist
import com.sonora.musiclocal.domain.model.ImportBatchState
import com.sonora.musiclocal.domain.model.MusicFolder
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.ui.components.AlbumArtwork
import com.sonora.musiclocal.ui.components.ImportBatchBanner
import com.sonora.musiclocal.ui.components.SongListItem
import com.sonora.musiclocal.ui.viewmodel.LibraryDetail

@Composable
internal fun SongsListView(
  songs: List<Song>,
  currentSongId: Long?,
  favoriteSongIds: Set<Long>,
  bottomPadding: Dp,
  showHeaderActions: Boolean,
  emptyMessage: String?,
  onPlaySongs: (List<Song>, Int) -> Unit,
  onShufflePlay: (List<Song>) -> Unit,
  onToggleFavorite: (Long) -> Unit,
  onOpenSongMenu: (Song) -> Unit,
  onRescan: () -> Unit,
  importBatchState: ImportBatchState = ImportBatchState(),
  onDismissImportBanner: () -> Unit = {},
  onImportAudio: (() -> Unit)? = null,
) {
  if (songs.isEmpty()) {
    Column(modifier = Modifier.fillMaxSize()) {
      if (importBatchState.isRunning || importBatchState.label.isNotBlank()) {
        ImportBatchBanner(
          state = importBatchState,
          onDismiss = onDismissImportBanner,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
      }
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        EmptyLibraryState(
          customMessage = emptyMessage,
          onRescan = if (emptyMessage == null) onRescan else null,
        )
      }
      if (emptyMessage == null && onImportAudio != null) {
        FilledTonalButton(
          onClick = onImportAudio,
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = 24.dp)
              .padding(bottom = bottomPadding)
              .height(48.dp)
              .testTag("empty_import_audio_btn"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Importar archivos de música")
        }
      }
    }
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
  ) {
    if (showHeaderActions && (importBatchState.isRunning || importBatchState.label.isNotBlank())) {
      item(key = "songs_import_banner") {
        ImportBatchBanner(
          state = importBatchState,
          onDismiss = onDismissImportBanner,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
      }
    }
    if (showHeaderActions) {
      item(key = "songs_header_actions") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilledTonalButton(
            onClick = { onPlaySongs(songs, 0) },
            modifier = Modifier.weight(1f).height(48.dp).testTag("play_all_btn"),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reproducir (${songs.size})")
          }
          Button(
            onClick = { onShufflePlay(songs) },
            modifier = Modifier.weight(1f).height(48.dp).testTag("shuffle_all_btn"),
          ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Aleatorio")
          }
        }
      }
    }

    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
      SongListItem(
        song = song,
        isCurrent = song.id == currentSongId,
        isFavorite = song.id in favoriteSongIds,
        onClick = { onPlaySongs(songs, index) },
        onToggleFavorite = { onToggleFavorite(song.id) },
        onOpenMenu = { onOpenSongMenu(song) },
      )
    }
  }
}

@Composable
internal fun DetailSongsView(
  detail: LibraryDetail,
  songs: List<Song>,
  currentSongId: Long?,
  favoriteSongIds: Set<Long>,
  bottomPadding: Dp,
  onPlaySongs: (List<Song>, Int) -> Unit,
  onShufflePlay: (List<Song>) -> Unit,
  onToggleFavorite: (Long) -> Unit,
  onOpenSongMenu: (Song) -> Unit,
) {
  if (songs.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Text(
        text =
          if (detail == LibraryDetail.FavoritesDetail) "Aún no tienes canciones favoritas."
          else "No hay canciones aquí todavía.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
  ) {
    item(key = "detail_header") {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FilledTonalButton(
          onClick = { onPlaySongs(songs, 0) },
          modifier = Modifier.weight(1f).height(48.dp),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Reproducir (${songs.size})")
        }
        Button(
          onClick = { onShufflePlay(songs) },
          modifier = Modifier.weight(1f).height(48.dp),
        ) {
          Icon(Icons.Rounded.Shuffle, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Aleatorio")
        }
      }
    }

    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
      SongListItem(
        song = song,
        isCurrent = song.id == currentSongId,
        isFavorite = song.id in favoriteSongIds,
        onClick = { onPlaySongs(songs, index) },
        onToggleFavorite = { onToggleFavorite(song.id) },
        onOpenMenu = { onOpenSongMenu(song) },
      )
    }
  }
}

@Composable
internal fun AlbumsGridView(
  albums: List<Album>,
  bottomPadding: Dp,
  onAlbumClick: (Album) -> Unit,
  onRescan: () -> Unit,
) {
  if (albums.isEmpty()) {
    EmptyLibraryState(onRescan = onRescan)
    return
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val columns = if (maxWidth >= 600.dp) 3 else 2
    LazyVerticalGrid(
      columns = GridCells.Fixed(columns),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      items(albums, key = { it.id }) { album ->
        Card(
          onClick = { onAlbumClick(album) },
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
          modifier = Modifier.fillMaxWidth().testTag("album_card_${album.id}"),
        ) {
          Column(modifier = Modifier.padding(10.dp)) {
            AlbumArtwork(
              artworkUri = album.artworkUri,
              contentDescription = "Álbum ${album.name}",
              modifier = Modifier.fillMaxWidth().aspectRatio(1f),
              shape = RoundedCornerShape(12.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = album.name,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${album.artist} • ${album.songCount} pistas",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun ArtistsListView(
  artists: List<Artist>,
  bottomPadding: Dp,
  onArtistClick: (Artist) -> Unit,
  onRescan: () -> Unit,
) {
  if (artists.isEmpty()) {
    EmptyLibraryState(onRescan = onRescan)
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
  ) {
    items(artists, key = { it.name }) { artist ->
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { onArtistClick(artist) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.size(50.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.Person,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = artist.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${artist.albumCount} álbumes • ${artist.songCount} canciones",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
internal fun FoldersListView(
  folders: List<MusicFolder>,
  bottomPadding: Dp,
  onFolderClick: (MusicFolder) -> Unit,
  onRescan: () -> Unit,
) {
  if (folders.isEmpty()) {
    EmptyLibraryState(onRescan = onRescan)
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
  ) {
    items(folders, key = { it.path }) { folder ->
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { onFolderClick(folder) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer,
          modifier = Modifier.size(48.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.Folder,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = folder.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${folder.songCount} archivos • ${folder.path}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
internal fun PlaylistsView(
  playlists: List<Playlist>,
  favoritesCount: Int,
  bottomPadding: Dp,
  onOpenFavorites: () -> Unit,
  onOpenPlaylist: (Playlist) -> Unit,
  onRenamePlaylist: (Playlist) -> Unit,
  onDeletePlaylist: (Long) -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item(key = "favorites_card") {
      Card(
        onClick = onOpenFavorites,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().testTag("favorites_playlist_card"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
              )
            }
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.favorites_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "$favoritesCount canciones marcadas",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
          }
        }
      }
    }

    items(playlists, key = { it.id }) { playlist ->
      var menuExpanded by remember { mutableStateOf(false) }

      Card(
        onClick = { onOpenPlaylist(playlist) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().testTag("playlist_card_${playlist.id}"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          AlbumArtwork(
            artworkUri = playlist.coverUri,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(10.dp),
          )
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = playlist.name,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${playlist.songCount} canciones",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Box {
            IconButton(onClick = { menuExpanded = true }) {
              Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones de playlist")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
              DropdownMenuItem(
                text = { Text("Renombrar") },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onRenamePlaylist(playlist)
                },
              )
              DropdownMenuItem(
                text = { Text("Eliminar") },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onDeletePlaylist(playlist.id)
                },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyLibraryState(
  customMessage: String? = null,
  onRescan: (() -> Unit)? = null,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.size(84.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Album,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(40.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(18.dp))
    Text(
      text = customMessage ?: stringResource(R.string.empty_library_title),
      style = MaterialTheme.typography.titleLarge,
      textAlign = TextAlign.Center,
    )
    if (customMessage == null) {
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.empty_library_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    if (onRescan != null) {
      Spacer(modifier = Modifier.height(20.dp))
      Button(onClick = onRescan, modifier = Modifier.height(48.dp)) {
        Icon(Icons.Rounded.Refresh, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.rescan_library))
      }
    }
  }
}
