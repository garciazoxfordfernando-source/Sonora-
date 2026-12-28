package com.sonora.musiclocal.domain.repository

import com.sonora.musiclocal.domain.model.Album
import com.sonora.musiclocal.domain.model.Artist
import com.sonora.musiclocal.domain.model.MusicFolder
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import kotlinx.coroutines.flow.Flow

interface MusicRepository {
  fun getAllSongsFlow(): Flow<List<Song>>

  fun searchSongsFlow(query: String): Flow<List<Song>>

  fun getAlbumsFlow(): Flow<List<Album>>

  fun getSongsByAlbumFlow(albumId: Long): Flow<List<Song>>

  fun getArtistsFlow(): Flow<List<Artist>>

  fun getSongsByArtistFlow(artist: String): Flow<List<Song>>

  fun getFoldersFlow(): Flow<List<MusicFolder>>

  fun getSongsByFolderFlow(folderPath: String): Flow<List<Song>>

  fun getFavoriteSongIdsFlow(): Flow<Set<Long>>

  fun getFavoriteSongsFlow(): Flow<List<Song>>

  fun getAllowedHiddenSongIdsFlow(): Flow<Set<Long>>

  fun getExcludedSongIdsFlow(): Flow<Set<Long>>

  fun getPlaylistsFlow(): Flow<List<Playlist>>

  fun getSongsForPlaylistFlow(playlistId: Long): Flow<List<Song>>

  fun getAllSongAudioConfigsFlow(): Flow<List<SongAudioConfig>>

  suspend fun getSongAudioConfig(songId: Long, stableUri: String? = null): SongAudioConfig

  suspend fun saveSongAudioConfig(config: SongAudioConfig)

  suspend fun scanDeviceMusic(): Int

  suspend fun toggleFavorite(songId: Long)

  suspend fun setHiddenSongAllowed(songId: Long, allowed: Boolean)

  suspend fun excludeSongFromLibrary(songId: Long)

  suspend fun restoreExcludedSongs()

  suspend fun createPlaylist(name: String): Long

  suspend fun renamePlaylist(playlistId: Long, newName: String)

  suspend fun deletePlaylist(playlistId: Long)

  suspend fun addSongToPlaylist(playlistId: Long, songId: Long)

  suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

  suspend fun importSongs(songs: List<Song>)

  suspend fun getAllSongContentUris(): Set<String>

  fun getSavedVideosFlow(): Flow<List<MusicVideoItem>>

  suspend fun getSavedVideoByUri(uri: String): MusicVideoItem?

  suspend fun getSavedVideoByFingerprint(fingerprint: String): MusicVideoItem?

  suspend fun saveVideo(video: MusicVideoItem)

  suspend fun saveVideos(videos: List<MusicVideoItem>)

  suspend fun setVideoInMusicLibrary(uri: String, inMusic: Boolean)

  suspend fun setVideoInVideoLibrary(uri: String, inVideo: Boolean)

  suspend fun updateVideoClassification(
    uri: String,
    classification: com.sonora.musiclocal.domain.model.VideoClassification,
    reason: String,
    isManual: Boolean,
    inMusic: Boolean,
    inVideo: Boolean,
  )

  suspend fun updateVideoAccessStatus(
    uri: String,
    status: com.sonora.musiclocal.domain.model.VideoAccessStatus,
  )

  suspend fun removeSavedVideo(uri: String)
}

interface SettingsRepository {
  val themeModeFlow: Flow<ThemeMode>
  val hideUnknownArtistFlow: Flow<Boolean>
  val musicSyncEnabledFlow: Flow<Boolean>
  val visualizerDisplayModeFlow: Flow<VisualizerDisplayMode>
  val overlayEverGrantedFlow: Flow<Boolean>
  val selectedVisualizerEffectFlow: Flow<VisualizerEffect>
  val dynamicUiEnabledFlow: Flow<Boolean>
  val lastDynamicThemeSeedArgbFlow: Flow<Int?>
  val lastDynamicThemeSongKeyFlow: Flow<String?>
  val musicVisualizationSettingsFlow: Flow<MusicVisualizationSettings>

  suspend fun setThemeMode(mode: ThemeMode)

  suspend fun setHideUnknownArtist(hide: Boolean)

  suspend fun setMusicSyncEnabled(enabled: Boolean)

  suspend fun setVisualizerDisplayMode(mode: VisualizerDisplayMode)

  suspend fun setOverlayEverGranted(granted: Boolean)

  suspend fun setSelectedVisualizerEffect(effect: VisualizerEffect)

  suspend fun setDynamicUiEnabled(enabled: Boolean)

  suspend fun setLastDynamicThemeAppearance(songKey: String, seedArgb: Int)

  suspend fun setMusicVisualizationSettings(settings: MusicVisualizationSettings)
}
