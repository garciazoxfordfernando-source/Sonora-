package com.sonora.musiclocal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.R
import com.sonora.musiclocal.domain.model.Album
import com.sonora.musiclocal.domain.model.Artist
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.ImportBatchState
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.MusicFolder
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.components.AlbumArtwork
import com.sonora.musiclocal.ui.components.EffectsTabView
import com.sonora.musiclocal.ui.components.SongListItem
import com.sonora.musiclocal.ui.components.VideosTabView
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.viewmodel.LibraryDetail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
  songs: List<Song>,
  searchResults: List<Song>,
  albums: List<Album>,
  artists: List<Artist>,
  folders: List<MusicFolder>,
  playlists: List<Playlist>,
  favoriteSongs: List<Song>,
  favoriteSongIds: Set<Long>,
  selectedTab: LibraryTab,
  searchQuery: String,
  isSearchActive: Boolean,
  isScanning: Boolean,
  detail: LibraryDetail?,
  detailSongs: List<Song>,
  currentSongId: Long?,
  sleepTimerActive: Boolean,
  hasMiniPlayer: Boolean,
  hideUnknownArtist: Boolean,
  hiddenSongsCount: Int,
  onSelectTab: (LibraryTab) -> Unit,
  onSetSearchActive: (Boolean) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onRescan: () -> Unit,
  onOpenDetail: (LibraryDetail) -> Unit,
  onCloseDetail: () -> Unit,
  onPlaySongs: (List<Song>, Int) -> Unit,
  onShufflePlay: (List<Song>) -> Unit,
  onToggleFavorite: (Long) -> Unit,
  onOpenSongMenu: (Song, Long?) -> Unit,
  onRequestCreatePlaylist: () -> Unit,
  onRequestRenamePlaylist: (Playlist) -> Unit,
  onDeletePlaylist: (Long) -> Unit,
  onOpenSleepTimer: () -> Unit,
  onOpenThemeSelector: () -> Unit,
  onOpenOverlaySettings: () -> Unit = {},
  onOpenMusicVisualization: () -> Unit = {},
  onOpenComponentsSettings: () -> Unit = {},
  isSonoraSystemAvailable: Boolean = false,
  onToggleHideUnknownArtist: (Boolean) -> Unit,
  onOpenHiddenSongs: () -> Unit,
  dynamicUiEnabled: Boolean = false,
  onToggleDynamicUi: (Boolean) -> Unit = {},
  selectedEffect: VisualizerEffect = VisualizerEffect.EQUALIZER,
  effectConfigurations: Map<VisualizerEffect, EffectConfiguration> = emptyMap(),
  lightingSettings: MusicVisualizationSettings = MusicVisualizationSettings.Default,
  isPlaying: Boolean = false,
  musicSyncEnabled: Boolean = false,
  activeSyncPalette: EdgeVisualPalette = EdgeVisualPalette.NormalEffect,
  visualizerDisplayMode: VisualizerDisplayMode = VisualizerDisplayMode.INTERNAL,
  onSelectEffect: (VisualizerEffect) -> Unit = {},
  onConfigureEffect: (VisualizerEffect) -> Unit = {},
  onToggleMusicSync: () -> Unit = {},
  onPreviewObservingChanged: (Boolean) -> Unit = {},
  onReadVisualizerFrame: (AudioVisualFrameBuffer) -> Unit = {},
  onReadMusicalFeatures: (MusicalFeatureState) -> Unit = {},
  savedVideos: List<MusicVideoItem> = emptyList(),
  isInspectingVideo: Boolean = false,
  onAddVideos: () -> Unit = {},
  onPlaySavedVideo: (MusicVideoItem) -> Unit = {},
  onRemoveSavedVideo: (String) -> Unit = {},
  onManualClassifyVideo: (String, VideoClassification) -> Unit = { _, _ -> },
  importBatchState: ImportBatchState = ImportBatchState(),
  onDismissImportBanner: () -> Unit = {},
  onImportAudio: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val bottomContentPadding = if (hasMiniPlayer) 96.dp else 20.dp
  val visibleTabs =
    remember(isSonoraSystemAvailable) {
      if (isSonoraSystemAvailable) LibraryTab.entries
      else LibraryTab.entries.filterNot { it == LibraryTab.VIDEOS }
    }
  val effectiveSelectedTab =
    if (selectedTab in visibleTabs) selectedTab else LibraryTab.SONGS

  if (detail != null) {
    BackHandler { onCloseDetail() }
  } else if (isSearchActive) {
    BackHandler { onSetSearchActive(false) }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      if (detail != null) {
        val detailTitle =
          when (detail) {
            is LibraryDetail.AlbumDetail -> detail.album.name
            is LibraryDetail.ArtistDetail -> detail.artist.name
            is LibraryDetail.FolderDetail -> detail.folder.name
            is LibraryDetail.PlaylistDetail -> detail.playlist.name
            LibraryDetail.FavoritesDetail -> stringResource(R.string.favorites_title)
          }
        TopAppBar(
          title = {
            Text(
              text = detailTitle,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          navigationIcon = {
            IconButton(
              onClick = onCloseDetail,
              modifier = Modifier.testTag("detail_back_btn"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Volver",
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
          ),
        )
      } else {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.background)
              .statusBarsPadding(),
        ) {
          if (isSearchActive) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                  IconButton(
                    onClick = { onSetSearchActive(false) },
                    modifier = Modifier.testTag("close_search_btn"),
                  ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar búsqueda")
                  }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("search_input"),
              )
            }
          } else {
            TopAppBar(
              title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Box(
                    modifier =
                      Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                          Brush.linearGradient(
                            colors =
                              listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary,
                              )
                          )
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.MusicNote,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onPrimary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  Spacer(modifier = Modifier.width(10.dp))
                  Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                  )
                }
              },
              actions = {
                IconButton(
                  onClick = { onSetSearchActive(true) },
                  modifier = Modifier.testTag("open_search_btn"),
                ) {
                  Icon(Icons.Rounded.Search, contentDescription = "Buscar música")
                }
                IconButton(
                  onClick = onOpenSleepTimer,
                  modifier = Modifier.testTag("topbar_timer_btn"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = "Temporizador de apagado",
                    tint =
                      if (sleepTimerActive) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                var moreExpanded by remember { mutableStateOf(false) }
                Box {
                  IconButton(
                    onClick = { moreExpanded = true },
                    modifier = Modifier.testTag("topbar_more_btn"),
                  ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones")
                  }
                  DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false },
                  ) {
                    DropdownMenuItem(
                      text = { Text("Importar música") },
                      leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onImportAudio()
                      },
                      modifier = Modifier.testTag("menu_import_audio"),
                    )
                    DropdownMenuItem(
                      text = { Text("Escanear biblioteca") },
                      leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onRescan()
                      },
                    )
                    DropdownMenuItem(
                      text = { Text("Tema claro / oscuro") },
                      leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onOpenThemeSelector()
                      },
                    )
                    DropdownMenuItem(
                      text = {
                        Text(
                          if (dynamicUiEnabled) "Interfaz dinámica: Activada"
                          else "Interfaz dinámica: Desactivada"
                        )
                      },
                      leadingIcon = {
                        Icon(
                          imageVector = Icons.Rounded.AutoAwesome,
                          contentDescription = null,
                          tint =
                            if (dynamicUiEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      },
                      onClick = {
                        moreExpanded = false
                        onToggleDynamicUi(!dynamicUiEnabled)
                      },
                      modifier = Modifier.testTag("menu_toggle_dynamic_ui"),
                    )
                    DropdownMenuItem(
                      text = {
                        Text(
                          if (hideUnknownArtist) "Ocultar audios sin artista: Sí"
                          else "Ocultar audios sin artista: No"
                        )
                      },
                      leadingIcon = {
                        Icon(
                          imageVector =
                            if (hideUnknownArtist) Icons.Rounded.VisibilityOff
                            else Icons.Rounded.Visibility,
                          contentDescription = null,
                        )
                      },
                      onClick = {
                        moreExpanded = false
                        onToggleHideUnknownArtist(!hideUnknownArtist)
                      },
                      modifier = Modifier.testTag("menu_toggle_hide_unknown_artist"),
                    )
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.overlay_settings_title)) },
                      leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onOpenOverlaySettings()
                      },
                      modifier = Modifier.testTag("menu_open_overlay_settings"),
                    )
                    if (isSonoraSystemAvailable) {
                      DropdownMenuItem(
                        text = { Text(stringResource(R.string.music_visualization_title)) },
                        leadingIcon = { Icon(Icons.Rounded.Movie, contentDescription = null) },
                        onClick = {
                          moreExpanded = false
                          onOpenMusicVisualization()
                        },
                        modifier = Modifier.testTag("menu_open_music_visualization"),
                      )
                    }
                    DropdownMenuItem(
                      text = { Text("${stringResource(R.string.components_settings_title)} · ${stringResource(R.string.sonora_system_title)}") },
                      leadingIcon = { Icon(Icons.Rounded.Extension, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onOpenComponentsSettings()
                      },
                      modifier = Modifier.testTag("menu_open_components_settings"),
                    )
                    DropdownMenuItem(
                      text = { Text("Audios ocultos ($hiddenSongsCount)") },
                      leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                      onClick = {
                        moreExpanded = false
                        onOpenHiddenSongs()
                      },
                      modifier = Modifier.testTag("menu_open_hidden_songs"),
                    )
                  }
                }
              },
              colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
              ),
            )

            PrimaryScrollableTabRow(
              selectedTabIndex = visibleTabs.indexOf(effectiveSelectedTab).coerceAtLeast(0),
              containerColor = MaterialTheme.colorScheme.background,
              edgePadding = 12.dp,
            ) {
              visibleTabs.forEach { tab ->
                Tab(
                  selected = effectiveSelectedTab == tab,
                  onClick = { onSelectTab(tab) },
                  text = {
                    Text(
                      text = stringResource(tab.labelResId),
                      fontWeight = if (effectiveSelectedTab == tab) FontWeight.Bold else FontWeight.Medium,
                    )
                  },
                  modifier = Modifier.testTag("tab_${tab.name.lowercase()}"),
                )
              }
            }
          }

          if (isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
          }
        }
      }
    },
    floatingActionButton = {
      if (detail == null && !isSearchActive) {
        when (effectiveSelectedTab) {
          LibraryTab.PLAYLISTS -> {
            FloatingActionButton(
              onClick = onRequestCreatePlaylist,
              modifier = Modifier.padding(bottom = if (hasMiniPlayer) 80.dp else 0.dp)
                .testTag("create_playlist_fab"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = "Crear playlist")
            }
          }
          LibraryTab.VIDEOS -> {
            if (isSonoraSystemAvailable) {
              FloatingActionButton(
                onClick = onAddVideos,
                modifier = Modifier.padding(bottom = if (hasMiniPlayer) 80.dp else 0.dp)
                  .testTag("add_videos_fab"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "Agregar vídeos")
              }
            }
          }
          else -> Unit
        }
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      when {
        detail != null -> {
          val activePlaylistId = (detail as? LibraryDetail.PlaylistDetail)?.playlist?.id
          DetailSongsView(
            detail = detail,
            songs = detailSongs,
            currentSongId = currentSongId,
            favoriteSongIds = favoriteSongIds,
            bottomPadding = bottomContentPadding,
            onPlaySongs = onPlaySongs,
            onShufflePlay = onShufflePlay,
            onToggleFavorite = onToggleFavorite,
            onOpenSongMenu = { song -> onOpenSongMenu(song, activePlaylistId) },
          )
        }

        isSearchActive -> {
          SongsListView(
            songs = searchResults,
            currentSongId = currentSongId,
            favoriteSongIds = favoriteSongIds,
            bottomPadding = bottomContentPadding,
            showHeaderActions = false,
            emptyMessage = "No hay resultados para \"$searchQuery\"",
            onPlaySongs = onPlaySongs,
            onShufflePlay = onShufflePlay,
            onToggleFavorite = onToggleFavorite,
            onOpenSongMenu = { song -> onOpenSongMenu(song, null) },
            onRescan = onRescan,
          )
        }

        else -> {
          AnimatedContent(targetState = effectiveSelectedTab, label = "library_tab") { tab ->
            when (tab) {
              LibraryTab.SONGS ->
                SongsListView(
                  songs = songs,
                  currentSongId = currentSongId,
                  favoriteSongIds = favoriteSongIds,
                  bottomPadding = bottomContentPadding,
                  showHeaderActions = true,
                  emptyMessage = null,
                  onPlaySongs = onPlaySongs,
                  onShufflePlay = onShufflePlay,
                  onToggleFavorite = onToggleFavorite,
                  onOpenSongMenu = { song -> onOpenSongMenu(song, null) },
                  onRescan = onRescan,
                  importBatchState = importBatchState,
                  onDismissImportBanner = onDismissImportBanner,
                  onImportAudio = onImportAudio,
                )

              LibraryTab.ALBUMS ->
                AlbumsGridView(
                  albums = albums,
                  bottomPadding = bottomContentPadding,
                  onAlbumClick = { onOpenDetail(LibraryDetail.AlbumDetail(it)) },
                  onRescan = onRescan,
                )

              LibraryTab.ARTISTS ->
                ArtistsListView(
                  artists = artists,
                  bottomPadding = bottomContentPadding,
                  onArtistClick = { onOpenDetail(LibraryDetail.ArtistDetail(it)) },
                  onRescan = onRescan,
                )

              LibraryTab.FOLDERS ->
                FoldersListView(
                  folders = folders,
                  bottomPadding = bottomContentPadding,
                  onFolderClick = { onOpenDetail(LibraryDetail.FolderDetail(it)) },
                  onRescan = onRescan,
                )

              LibraryTab.PLAYLISTS ->
                PlaylistsView(
                  playlists = playlists,
                  favoritesCount = favoriteSongs.size,
                  bottomPadding = bottomContentPadding,
                  onOpenFavorites = { onOpenDetail(LibraryDetail.FavoritesDetail) },
                  onOpenPlaylist = { onOpenDetail(LibraryDetail.PlaylistDetail(it)) },
                  onRenamePlaylist = onRequestRenamePlaylist,
                  onDeletePlaylist = onDeletePlaylist,
                )

              LibraryTab.EFFECTS ->
                EffectsTabView(
                  selectedEffect = selectedEffect,
                  effectConfigurations = effectConfigurations,
                  lightingSettings = lightingSettings,
                  isPlaying = isPlaying,
                  musicSyncEnabled = musicSyncEnabled,
                  activePalette = activeSyncPalette,
                  displayMode = visualizerDisplayMode,
                  bottomPadding = bottomContentPadding,
                  onSelectEffect = onSelectEffect,
                  onConfigureEffect = onConfigureEffect,
                  onToggleMusicSync = onToggleMusicSync,
                  onOpenOverlaySettings = onOpenOverlaySettings,
                  onPreviewObservingChanged = onPreviewObservingChanged,
                  onReadFeatures = onReadMusicalFeatures,
                )

              LibraryTab.VIDEOS ->
                if (isSonoraSystemAvailable) {
                  VideosTabView(
                    videos = savedVideos,
                    isInspectingVideo = isInspectingVideo,
                    bottomPadding = bottomContentPadding,
                    onAddVideos = onAddVideos,
                    onPlayVideo = onPlaySavedVideo,
                    onRemoveVideo = onRemoveSavedVideo,
                    onManualClassify = onManualClassifyVideo,
                    importBatchState = importBatchState,
                    onDismissImportBanner = onDismissImportBanner,
                  )
                }
            }
          }
        }
      }
    }
  }
}
