package com.sonora.musiclocal.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonora.musiclocal.domain.model.Album
import com.sonora.musiclocal.domain.model.Artist
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.MusicFolder
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.repository.MusicRepository
import com.sonora.musiclocal.domain.repository.SettingsRepository
import com.sonora.musiclocal.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryDetail {
  data class AlbumDetail(val album: Album) : LibraryDetail
  data class ArtistDetail(val artist: Artist) : LibraryDetail
  data class FolderDetail(val folder: MusicFolder) : LibraryDetail
  data class PlaylistDetail(val playlist: Playlist) : LibraryDetail
  data object FavoritesDetail : LibraryDetail
}

object LibraryFilter {
  fun isSongBlocked(
    song: Song,
    hideUnknownArtist: Boolean,
    allowedHiddenIds: Set<Long>,
    excludedIds: Set<Long> = emptySet(),
  ): Boolean {
    if (song.id in excludedIds) return true
    return hideUnknownArtist && song.isHiddenCandidate && song.id !in allowedHiddenIds
  }

  fun filterVisibleSongs(
    songs: List<Song>,
    hideUnknownArtist: Boolean,
    allowedHiddenIds: Set<Long>,
    excludedIds: Set<Long> = emptySet(),
  ): List<Song> {
    if (!hideUnknownArtist && excludedIds.isEmpty()) return songs
    return songs.filterNot { isSongBlocked(it, hideUnknownArtist, allowedHiddenIds, excludedIds) }
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
  private val musicRepository: MusicRepository,
  private val settingsRepository: SettingsRepository,
  private val playbackController: PlaybackController,
) : ViewModel() {

  private val _selectedTab = MutableStateFlow(LibraryTab.SONGS)
  val selectedTab: StateFlow<LibraryTab> = _selectedTab.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _isSearchActive = MutableStateFlow(false)
  val isSearchActive: StateFlow<Boolean> = _isSearchActive.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _detail = MutableStateFlow<LibraryDetail?>(null)
  val detail: StateFlow<LibraryDetail?> = _detail.asStateFlow()

  val hideUnknownArtist: StateFlow<Boolean> =
    settingsRepository.hideUnknownArtistFlow
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

  val allowedHiddenSongIds: StateFlow<Set<Long>> =
    musicRepository.getAllowedHiddenSongIdsFlow()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

  private val excludedSongIdsFlow = musicRepository.getExcludedSongIdsFlow()
  private val allSongsFlow = musicRepository.getAllSongsFlow()
  private val linkedMusicVideosAsSongsFlow =
    musicRepository.getSavedVideosFlow().map { videos ->
      videos
        .filter { it.isRecognizedMusicVideo && it.inMusicLibrary }
        .map { it.toMusicLibrarySong() }
    }

  val hiddenSongs: StateFlow<List<Song>> =
    combine(allSongsFlow, excludedSongIdsFlow) { list, excludedIds ->
      list.filter { it.isHiddenCandidate && it.id !in excludedIds }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val songs: StateFlow<List<Song>> =
    combine(
      allSongsFlow,
      linkedMusicVideosAsSongsFlow,
      settingsRepository.hideUnknownArtistFlow,
      musicRepository.getAllowedHiddenSongIdsFlow(),
      excludedSongIdsFlow,
    ) { allSongs, linkedVideos, hide, allowedIds, excludedIds ->
      val visibleAudio = LibraryFilter.filterVisibleSongs(allSongs, hide, allowedIds, excludedIds)
      if (linkedVideos.isEmpty()) visibleAudio
      else (visibleAudio + linkedVideos).sortedBy { it.title.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val searchResults: StateFlow<List<Song>> =
    combine(
      _searchQuery.flatMapLatest { query -> musicRepository.searchSongsFlow(query) },
      _searchQuery,
      linkedMusicVideosAsSongsFlow,
      settingsRepository.hideUnknownArtistFlow,
      musicRepository.getAllowedHiddenSongIdsFlow(),
      excludedSongIdsFlow,
    ) { values ->
      @Suppress("UNCHECKED_CAST")
      val found = values[0] as List<Song>
      val query = (values[1] as String).trim().lowercase()
      @Suppress("UNCHECKED_CAST")
      val linkedVideos = values[2] as List<Song>
      val hide = values[3] as Boolean
      @Suppress("UNCHECKED_CAST")
      val allowedIds = values[4] as Set<Long>
      @Suppress("UNCHECKED_CAST")
      val excludedIds = values[5] as Set<Long>

      val visibleAudio = LibraryFilter.filterVisibleSongs(found, hide, allowedIds, excludedIds)
      val matchedVideos =
        if (query.isEmpty()) linkedVideos
        else linkedVideos.filter {
          it.title.lowercase().contains(query) ||
            it.artist.lowercase().contains(query) ||
            it.album.lowercase().contains(query)
        }
      if (matchedVideos.isEmpty()) visibleAudio
      else (visibleAudio + matchedVideos).sortedBy { it.title.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val albums: StateFlow<List<Album>> =
    songs
      .map { visibleSongs ->
        visibleSongs
          .groupBy { it.albumId }
          .map { (albumId, group) ->
            val first = group.first()
            Album(
              id = albumId,
              name = first.album,
              artist = first.artist,
              songCount = group.size,
              artworkUri = first.albumArtUri,
            )
          }
          .sortedBy { it.name.lowercase() }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val artists: StateFlow<List<Artist>> =
    songs
      .map { visibleSongs ->
        visibleSongs
          .groupBy { it.artist }
          .map { (artistName, group) ->
            Artist(
              name = artistName,
              songCount = group.size,
              albumCount = group.map { it.albumId }.distinct().size,
              artworkUri = group.first().albumArtUri,
            )
          }
          .sortedBy { it.name.lowercase() }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val folders: StateFlow<List<MusicFolder>> =
    songs
      .map { visibleSongs ->
        visibleSongs
          .groupBy { it.folderPath }
          .map { (path, group) ->
            MusicFolder(
              path = path,
              name = group.first().folderName,
              songCount = group.size,
            )
          }
          .sortedBy { it.name.lowercase() }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val playlists: StateFlow<List<Playlist>> =
    musicRepository.getPlaylistsFlow()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val favoriteSongIds: StateFlow<Set<Long>> =
    musicRepository.getFavoriteSongIdsFlow()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

  val favoriteSongs: StateFlow<List<Song>> =
    combine(
      musicRepository.getFavoriteSongsFlow(),
      settingsRepository.hideUnknownArtistFlow,
      musicRepository.getAllowedHiddenSongIdsFlow(),
      excludedSongIdsFlow,
    ) { favorites, hide, allowedIds, excludedIds ->
      LibraryFilter.filterVisibleSongs(favorites, hide, allowedIds, excludedIds)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val detailSongs: StateFlow<List<Song>> =
    combine(
      _detail.flatMapLatest { activeDetail ->
        when (activeDetail) {
          is LibraryDetail.AlbumDetail -> musicRepository.getSongsByAlbumFlow(activeDetail.album.id)
          is LibraryDetail.ArtistDetail -> musicRepository.getSongsByArtistFlow(activeDetail.artist.name)
          is LibraryDetail.FolderDetail -> musicRepository.getSongsByFolderFlow(activeDetail.folder.path)
          is LibraryDetail.PlaylistDetail -> musicRepository.getSongsForPlaylistFlow(activeDetail.playlist.id)
          LibraryDetail.FavoritesDetail -> musicRepository.getFavoriteSongsFlow()
          null -> flowOf(emptyList())
        }
      },
      settingsRepository.hideUnknownArtistFlow,
      musicRepository.getAllowedHiddenSongIdsFlow(),
      excludedSongIdsFlow,
    ) { list, hide, allowedIds, excludedIds ->
      LibraryFilter.filterVisibleSongs(list, hide, allowedIds, excludedIds)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val themeMode: StateFlow<ThemeMode> =
    settingsRepository.themeModeFlow
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

  init {
    viewModelScope.launch {
      combine(
        allSongsFlow,
        settingsRepository.hideUnknownArtistFlow,
        musicRepository.getAllowedHiddenSongIdsFlow(),
        excludedSongIdsFlow,
      ) { allSongs, hide, allowedIds, excludedIds ->
        allSongs
          .filter { LibraryFilter.isSongBlocked(it, hide, allowedIds, excludedIds) }
          .map { it.id }
          .toSet()
      }.collect { blockedIds ->
        playbackController.updateBlockedSongIds(blockedIds)
      }
    }
  }

  fun selectTab(tab: LibraryTab) {
    _selectedTab.value = tab
  }

  fun setSearchActive(active: Boolean) {
    _isSearchActive.value = active
    if (!active) _searchQuery.value = ""
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun openDetail(detail: LibraryDetail) {
    _detail.value = detail
  }

  fun closeDetail() {
    _detail.value = null
  }

  fun scanLibrary() {
    if (_isScanning.value) return
    viewModelScope.launch {
      _isScanning.value = true
      runCatching { musicRepository.scanDeviceMusic() }
      _isScanning.value = false
    }
  }

  fun toggleFavorite(songId: Long) {
    viewModelScope.launch { musicRepository.toggleFavorite(songId) }
  }

  fun setHideUnknownArtist(hide: Boolean) {
    viewModelScope.launch { settingsRepository.setHideUnknownArtist(hide) }
  }

  fun setHiddenSongAllowed(songId: Long, allowed: Boolean) {
    viewModelScope.launch { musicRepository.setHiddenSongAllowed(songId, allowed) }
  }

  fun excludeSongFromLibrary(songId: Long) {
    playbackController.removeSongFromQueueById(songId)
    viewModelScope.launch { musicRepository.excludeSongFromLibrary(songId) }
  }

  fun removeSongOrVideoFromMusicLibrary(song: Song) {
    if (song.isVideo) {
      viewModelScope.launch { musicRepository.setVideoInMusicLibrary(song.contentUri, false) }
    } else {
      excludeSongFromLibrary(song.id)
    }
  }

  fun createPlaylist(name: String) {
    if (name.isBlank()) return
    viewModelScope.launch { musicRepository.createPlaylist(name) }
  }

  fun renamePlaylist(playlistId: Long, newName: String) {
    if (newName.isBlank()) return
    viewModelScope.launch { musicRepository.renamePlaylist(playlistId, newName) }
  }

  fun deletePlaylist(playlistId: Long) {
    viewModelScope.launch {
      if ((_detail.value as? LibraryDetail.PlaylistDetail)?.playlist?.id == playlistId) {
        _detail.value = null
      }
      musicRepository.deletePlaylist(playlistId)
    }
  }

  fun addSongToPlaylist(playlistId: Long, songId: Long) {
    viewModelScope.launch { musicRepository.addSongToPlaylist(playlistId, songId) }
  }

  fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
    viewModelScope.launch { musicRepository.removeSongFromPlaylist(playlistId, songId) }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { settingsRepository.setThemeMode(mode) }
  }
}
