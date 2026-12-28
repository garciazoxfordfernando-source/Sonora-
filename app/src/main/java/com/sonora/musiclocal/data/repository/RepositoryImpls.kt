package com.sonora.musiclocal.data.repository

import com.sonora.musiclocal.data.local.db.AllowedHiddenSongEntity
import com.sonora.musiclocal.data.local.db.ExcludedSongEntity
import com.sonora.musiclocal.data.local.db.MusicDao
import com.sonora.musiclocal.data.local.db.PlaylistEntity
import com.sonora.musiclocal.data.local.db.SavedVideoEntity
import com.sonora.musiclocal.data.local.db.SongAudioConfigEntity
import com.sonora.musiclocal.data.local.db.SongEntity
import com.sonora.musiclocal.data.local.mediastore.MediaStoreScanner
import com.sonora.musiclocal.data.local.preferences.PreferencesDataStore
import com.sonora.musiclocal.domain.model.Album
import com.sonora.musiclocal.domain.model.Artist
import com.sonora.musiclocal.domain.model.MusicFolder
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.domain.repository.MusicRepository
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class MusicRepositoryImpl @Inject constructor(
  private val musicDao: MusicDao,
  private val scanner: MediaStoreScanner,
) : MusicRepository {

  override fun getAllSongsFlow(): Flow<List<Song>> =
    musicDao.getAllSongsFlow().map { list -> list.map { it.toDomain() } }

  override fun searchSongsFlow(query: String): Flow<List<Song>> {
    val trimmed = query.trim()
    return if (trimmed.isEmpty()) {
      getAllSongsFlow()
    } else {
      musicDao.searchSongsFlow(trimmed).map { list -> list.map { it.toDomain() } }
    }
  }

  override fun getAlbumsFlow(): Flow<List<Album>> =
    musicDao.getAllSongsFlow().map { entities ->
      entities
        .groupBy { it.albumId }
        .map { (albumId, songs) ->
          val first = songs.first()
          Album(
            id = albumId,
            name = first.album,
            artist = first.artist,
            songCount = songs.size,
            artworkUri = first.albumArtUri,
          )
        }
        .sortedBy { it.name.lowercase() }
    }

  override fun getSongsByAlbumFlow(albumId: Long): Flow<List<Song>> =
    musicDao.getSongsByAlbumFlow(albumId).map { list -> list.map { it.toDomain() } }

  override fun getArtistsFlow(): Flow<List<Artist>> =
    musicDao.getAllSongsFlow().map { entities ->
      entities
        .groupBy { it.artist }
        .map { (artistName, songs) ->
          Artist(
            name = artistName,
            songCount = songs.size,
            albumCount = songs.map { it.albumId }.distinct().size,
            artworkUri = songs.first().albumArtUri,
          )
        }
        .sortedBy { it.name.lowercase() }
    }

  override fun getSongsByArtistFlow(artist: String): Flow<List<Song>> =
    musicDao.getSongsByArtistFlow(artist).map { list -> list.map { it.toDomain() } }

  override fun getFoldersFlow(): Flow<List<MusicFolder>> =
    musicDao.getAllSongsFlow().map { entities ->
      entities
        .groupBy { it.folderPath }
        .map { (path, songs) ->
          MusicFolder(
            path = path,
            name = songs.first().folderName,
            songCount = songs.size,
          )
        }
        .sortedBy { it.name.lowercase() }
    }

  override fun getSongsByFolderFlow(folderPath: String): Flow<List<Song>> =
    musicDao.getSongsByFolderFlow(folderPath).map { list -> list.map { it.toDomain() } }

  override fun getFavoriteSongIdsFlow(): Flow<Set<Long>> =
    musicDao.getFavoriteSongIdsFlow().map { it.toSet() }

  override fun getFavoriteSongsFlow(): Flow<List<Song>> =
    musicDao.getFavoriteSongsFlow().map { list -> list.map { it.toDomain() } }

  override fun getAllowedHiddenSongIdsFlow(): Flow<Set<Long>> =
    musicDao.getAllowedHiddenSongIdsFlow().map { it.toSet() }

  override fun getExcludedSongIdsFlow(): Flow<Set<Long>> =
    musicDao.getExcludedSongIdsFlow().map { it.toSet() }

  override fun getPlaylistsFlow(): Flow<List<Playlist>> =
    musicDao.getPlaylistsFlow().map { list ->
      list.map { tuple ->
        Playlist(
          id = tuple.id,
          name = tuple.name,
          createdAt = tuple.createdAt,
          songCount = tuple.songCount,
          coverUri = tuple.coverUri,
        )
      }
    }

  override fun getSongsForPlaylistFlow(playlistId: Long): Flow<List<Song>> =
    musicDao.getSongsForPlaylistFlow(playlistId).map { list -> list.map { it.toDomain() } }

  override fun getAllSongAudioConfigsFlow(): Flow<List<SongAudioConfig>> =
    musicDao.getAllSongAudioConfigsFlow().map { list -> list.map { it.toDomain() } }

  override suspend fun getSongAudioConfig(songId: Long, stableUri: String?): SongAudioConfig {
    val byId = musicDao.getSongAudioConfig(songId)?.toDomain()
    if (byId != null) return byId
    if (!stableUri.isNullOrBlank()) {
      val byUri = musicDao.getSongAudioConfigByUri(stableUri)?.toDomain()
      if (byUri != null) {
        return byUri.copy(songId = songId, stableUri = stableUri)
      }
    }
    return SongAudioConfig.defaultFor(songId = songId, stableUri = stableUri.orEmpty())
  }

  override suspend fun saveSongAudioConfig(config: SongAudioConfig) {
    musicDao.upsertSongAudioConfig(SongAudioConfigEntity.fromDomain(config))
  }

  override suspend fun scanDeviceMusic(): Int {
    val scanned = scanner.scanAudioFiles()
    musicDao.syncSongs(scanned.map { SongEntity.fromDomain(it) })
    return scanned.size
  }

  override suspend fun toggleFavorite(songId: Long) {
    musicDao.toggleFavorite(songId)
  }

  override suspend fun setHiddenSongAllowed(songId: Long, allowed: Boolean) {
    if (allowed) {
      musicDao.insertAllowedHiddenSong(AllowedHiddenSongEntity(songId = songId))
    } else {
      musicDao.deleteAllowedHiddenSong(songId)
    }
  }

  override suspend fun excludeSongFromLibrary(songId: Long) {
    musicDao.insertExcludedSong(ExcludedSongEntity(songId = songId))
  }

  override suspend fun restoreExcludedSongs() {
    musicDao.clearExcludedSongs()
  }

  override suspend fun createPlaylist(name: String): Long =
    musicDao.insertPlaylist(PlaylistEntity(name = name.trim()))

  override suspend fun renamePlaylist(playlistId: Long, newName: String) {
    musicDao.renamePlaylist(playlistId, newName.trim())
  }

  override suspend fun deletePlaylist(playlistId: Long) {
    musicDao.deletePlaylist(playlistId)
  }

  override suspend fun addSongToPlaylist(playlistId: Long, songId: Long) {
    musicDao.addSongToPlaylist(playlistId, songId)
  }

  override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
    musicDao.removeSongFromPlaylist(playlistId, songId)
  }

  override suspend fun importSongs(songs: List<Song>) {
    if (songs.isEmpty()) return
    musicDao.upsertSongs(songs.map { SongEntity.fromDomain(it) })
  }

  override suspend fun getAllSongContentUris(): Set<String> =
    musicDao.getAllSongContentUris().toSet()

  override fun getSavedVideosFlow(): Flow<List<MusicVideoItem>> =
    musicDao.getSavedVideosFlow().map { list -> list.map { it.toDomain() } }

  override suspend fun getSavedVideoByUri(uri: String): MusicVideoItem? =
    musicDao.getSavedVideoByUri(uri)?.toDomain()

  override suspend fun getSavedVideoByFingerprint(fingerprint: String): MusicVideoItem? =
    if (fingerprint.isBlank()) null else musicDao.getSavedVideoByFingerprint(fingerprint)?.toDomain()

  override suspend fun saveVideo(video: MusicVideoItem) {
    musicDao.upsertSavedVideo(SavedVideoEntity.fromDomain(video))
  }

  override suspend fun saveVideos(videos: List<MusicVideoItem>) {
    if (videos.isEmpty()) return
    val baseTime = System.currentTimeMillis()
    musicDao.upsertSavedVideos(
      videos.mapIndexed { idx, video ->
        SavedVideoEntity.fromDomain(video, addedAt = baseTime + (videos.size - idx))
      }
    )
  }

  override suspend fun setVideoInMusicLibrary(uri: String, inMusic: Boolean) {
    musicDao.setVideoInMusicLibrary(uri, inMusic)
  }

  override suspend fun setVideoInVideoLibrary(uri: String, inVideo: Boolean) {
    musicDao.setVideoInVideoLibrary(uri, inVideo)
  }

  override suspend fun updateVideoClassification(
    uri: String,
    classification: com.sonora.musiclocal.domain.model.VideoClassification,
    reason: String,
    isManual: Boolean,
    inMusic: Boolean,
    inVideo: Boolean,
  ) {
    musicDao.updateVideoClassification(
      uri = uri,
      classification = classification.name,
      reason = reason,
      isManual = isManual,
      inMusic = inMusic,
      inVideo = inVideo,
    )
  }

  override suspend fun updateVideoAccessStatus(
    uri: String,
    status: com.sonora.musiclocal.domain.model.VideoAccessStatus,
  ) {
    musicDao.updateVideoAccessStatus(uri, status.name)
  }

  override suspend fun removeSavedVideo(uri: String) {
    musicDao.deleteSavedVideo(uri)
  }
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
  private val prefs: PreferencesDataStore,
) : SettingsRepository {
  override val themeModeFlow: Flow<ThemeMode> = prefs.themeModeFlow
  override val hideUnknownArtistFlow: Flow<Boolean> = prefs.hideUnknownArtistFlow
  override val musicSyncEnabledFlow: Flow<Boolean> = prefs.musicSyncEnabledFlow
  override val visualizerDisplayModeFlow: Flow<VisualizerDisplayMode> =
    prefs.visualizerDisplayModeFlow
  override val overlayEverGrantedFlow: Flow<Boolean> = prefs.overlayEverGrantedFlow
  override val selectedVisualizerEffectFlow: Flow<VisualizerEffect> =
    prefs.selectedVisualizerEffectFlow
  override val dynamicUiEnabledFlow: Flow<Boolean> = prefs.dynamicUiEnabledFlow
  override val lastDynamicThemeSeedArgbFlow: Flow<Int?> = prefs.lastDynamicThemeSeedArgbFlow
  override val lastDynamicThemeSongKeyFlow: Flow<String?> = prefs.lastDynamicThemeSongKeyFlow
  override val musicVisualizationSettingsFlow: Flow<MusicVisualizationSettings> =
    prefs.musicVisualizationSettingsFlow

  override suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)

  override suspend fun setHideUnknownArtist(hide: Boolean) = prefs.setHideUnknownArtist(hide)

  override suspend fun setMusicSyncEnabled(enabled: Boolean) = prefs.setMusicSyncEnabled(enabled)

  override suspend fun setVisualizerDisplayMode(mode: VisualizerDisplayMode) =
    prefs.setVisualizerDisplayMode(mode)

  override suspend fun setOverlayEverGranted(granted: Boolean) =
    prefs.setOverlayEverGranted(granted)

  override suspend fun setSelectedVisualizerEffect(effect: VisualizerEffect) =
    prefs.setSelectedVisualizerEffect(effect)

  override suspend fun setDynamicUiEnabled(enabled: Boolean) = prefs.setDynamicUiEnabled(enabled)

  override suspend fun setLastDynamicThemeAppearance(songKey: String, seedArgb: Int) =
    prefs.setLastDynamicThemeAppearance(songKey, seedArgb)

  override suspend fun setMusicVisualizationSettings(settings: MusicVisualizationSettings) =
    prefs.setMusicVisualizationSettings(settings)
}
