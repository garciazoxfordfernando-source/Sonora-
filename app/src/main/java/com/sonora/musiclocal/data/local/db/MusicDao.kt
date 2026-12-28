package com.sonora.musiclocal.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {
  @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
  fun getAllSongsFlow(): Flow<List<SongEntity>>

  @Query(
    """
    SELECT * FROM songs
    WHERE title LIKE '%' || :query || '%'
       OR artist LIKE '%' || :query || '%'
       OR album LIKE '%' || :query || '%'
       OR folderName LIKE '%' || :query || '%'
    ORDER BY title COLLATE NOCASE ASC
    """
  )
  fun searchSongsFlow(query: String): Flow<List<SongEntity>>

  @Query("SELECT * FROM songs WHERE albumId = :albumId ORDER BY trackNumber ASC, title COLLATE NOCASE ASC")
  fun getSongsByAlbumFlow(albumId: Long): Flow<List<SongEntity>>

  @Query("SELECT * FROM songs WHERE artist = :artist ORDER BY album COLLATE NOCASE ASC, trackNumber ASC, title COLLATE NOCASE ASC")
  fun getSongsByArtistFlow(artist: String): Flow<List<SongEntity>>

  @Query("SELECT * FROM songs WHERE folderPath = :folderPath ORDER BY title COLLATE NOCASE ASC")
  fun getSongsByFolderFlow(folderPath: String): Flow<List<SongEntity>>

  @Query("SELECT id FROM songs WHERE source = 'MEDIASTORE'")
  suspend fun getMediaStoreSongIds(): List<Long>

  @Query("SELECT contentUri FROM songs")
  suspend fun getAllSongContentUris(): List<String>

  @Upsert
  suspend fun upsertSongs(songs: List<SongEntity>)

  @Query("DELETE FROM songs WHERE id IN (:ids)")
  suspend fun deleteSongsByIds(ids: List<Long>)

  @Query("DELETE FROM songs WHERE source = 'MEDIASTORE'")
  suspend fun deleteMediaStoreSongs()

  @Transaction
  suspend fun syncSongs(songs: List<SongEntity>) {
    if (songs.isEmpty()) {
      deleteMediaStoreSongs()
      return
    }
    val incomingIds = songs.map { it.id }.toSet()
    val existingIds = getMediaStoreSongIds()
    val removedIds = existingIds.filter { it !in incomingIds }
    removedIds.chunked(500).forEach { chunk -> deleteSongsByIds(chunk) }
    songs.chunked(500).forEach { chunk -> upsertSongs(chunk) }
  }

  // Allowed hidden songs (manual allowlist)
  @Query("SELECT songId FROM allowed_hidden_songs")
  fun getAllowedHiddenSongIdsFlow(): Flow<List<Long>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllowedHiddenSong(entity: AllowedHiddenSongEntity)

  @Query("DELETE FROM allowed_hidden_songs WHERE songId = :songId")
  suspend fun deleteAllowedHiddenSong(songId: Long)

  // Manually removed from Sonora library (original files untouched)
  @Query("SELECT songId FROM excluded_songs")
  fun getExcludedSongIdsFlow(): Flow<List<Long>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertExcludedSong(entity: ExcludedSongEntity)

  @Query("DELETE FROM excluded_songs")
  suspend fun clearExcludedSongs()

  // Per-song audio processing configurations
  @Query("SELECT * FROM song_audio_configs")
  fun getAllSongAudioConfigsFlow(): Flow<List<SongAudioConfigEntity>>

  @Query("SELECT * FROM song_audio_configs WHERE songId = :songId LIMIT 1")
  suspend fun getSongAudioConfig(songId: Long): SongAudioConfigEntity?

  @Query("SELECT * FROM song_audio_configs WHERE stableUri = :stableUri LIMIT 1")
  suspend fun getSongAudioConfigByUri(stableUri: String): SongAudioConfigEntity?

  @Upsert
  suspend fun upsertSongAudioConfig(config: SongAudioConfigEntity)

  @Query("DELETE FROM song_audio_configs WHERE songId = :songId")
  suspend fun deleteSongAudioConfig(songId: Long)

  // Favorites
  @Query("SELECT songId FROM favorite_songs")
  fun getFavoriteSongIdsFlow(): Flow<List<Long>>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN favorite_songs f ON s.id = f.songId
    ORDER BY f.addedAt DESC
    """
  )
  fun getFavoriteSongsFlow(): Flow<List<SongEntity>>

  @Query("SELECT EXISTS(SELECT 1 FROM favorite_songs WHERE songId = :songId)")
  suspend fun isFavorite(songId: Long): Boolean

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFavorite(favorite: FavoriteSongEntity)

  @Query("DELETE FROM favorite_songs WHERE songId = :songId")
  suspend fun deleteFavorite(songId: Long)

  @Transaction
  suspend fun toggleFavorite(songId: Long) {
    if (isFavorite(songId)) {
      deleteFavorite(songId)
    } else {
      insertFavorite(FavoriteSongEntity(songId = songId))
    }
  }

  // Playlists
  @Query(
    """
    SELECT p.id, p.name, p.createdAt,
           COUNT(ps.songId) AS songCount,
           (SELECT s.albumArtUri FROM songs s
            INNER JOIN playlist_songs ps2 ON s.id = ps2.songId
            WHERE ps2.playlistId = p.id
            ORDER BY ps2.position ASC LIMIT 1) AS coverUri
    FROM playlists p
    LEFT JOIN playlist_songs ps ON p.id = ps.playlistId
    GROUP BY p.id
    ORDER BY p.createdAt DESC
    """
  )
  fun getPlaylistsFlow(): Flow<List<PlaylistSummaryTuple>>

  @Query(
    """
    SELECT s.* FROM songs s
    INNER JOIN playlist_songs ps ON s.id = ps.songId
    WHERE ps.playlistId = :playlistId
    ORDER BY ps.position ASC, ps.addedAt ASC
    """
  )
  fun getSongsForPlaylistFlow(playlistId: Long): Flow<List<SongEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylist(playlist: PlaylistEntity): Long

  @Query("UPDATE playlists SET name = :newName WHERE id = :playlistId")
  suspend fun renamePlaylist(playlistId: Long, newName: String)

  @Query("DELETE FROM playlists WHERE id = :playlistId")
  suspend fun deletePlaylist(playlistId: Long)

  @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :playlistId")
  suspend fun getNextPlaylistPosition(playlistId: Long): Int

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPlaylistSong(crossRef: PlaylistSongCrossRef)

  @Transaction
  suspend fun addSongToPlaylist(playlistId: Long, songId: Long) {
    val nextPos = getNextPlaylistPosition(playlistId)
    insertPlaylistSong(PlaylistSongCrossRef(playlistId = playlistId, songId = songId, position = nextPos))
  }

  @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
  suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

  // Saved local videos (zero-permission picker library with shared Música/Vídeos musicales references)
  @Query("SELECT * FROM saved_videos ORDER BY addedAt DESC")
  fun getSavedVideosFlow(): Flow<List<SavedVideoEntity>>

  @Query("SELECT * FROM saved_videos WHERE uri = :uri LIMIT 1")
  suspend fun getSavedVideoByUri(uri: String): SavedVideoEntity?

  @Query("SELECT * FROM saved_videos WHERE contentFingerprint = :fingerprint AND contentFingerprint != '' LIMIT 1")
  suspend fun getSavedVideoByFingerprint(fingerprint: String): SavedVideoEntity?

  @Upsert
  suspend fun upsertSavedVideo(video: SavedVideoEntity)

  @Upsert
  suspend fun upsertSavedVideos(videos: List<SavedVideoEntity>)

  @Query("UPDATE saved_videos SET inMusicLibrary = :inMusic WHERE uri = :uri")
  suspend fun setVideoInMusicLibrary(uri: String, inMusic: Boolean)

  @Query("UPDATE saved_videos SET inVideoLibrary = :inVideo WHERE uri = :uri")
  suspend fun setVideoInVideoLibrary(uri: String, inVideo: Boolean)

  @Query(
    """
    UPDATE saved_videos
    SET classification = :classification,
        classificationReason = :reason,
        isManualClassification = :isManual,
        inMusicLibrary = :inMusic,
        inVideoLibrary = :inVideo
    WHERE uri = :uri
    """
  )
  suspend fun updateVideoClassification(
    uri: String,
    classification: String,
    reason: String,
    isManual: Boolean,
    inMusic: Boolean,
    inVideo: Boolean,
  )

  @Query("UPDATE saved_videos SET accessStatus = :status WHERE uri = :uri")
  suspend fun updateVideoAccessStatus(uri: String, status: String)

  @Query("DELETE FROM saved_videos WHERE uri = :uri")
  suspend fun deleteSavedVideo(uri: String)
}
