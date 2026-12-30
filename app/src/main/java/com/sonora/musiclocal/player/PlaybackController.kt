package com.sonora.musiclocal.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.TextureView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.sonora.musiclocal.data.local.preferences.AudioEnhancementSettings
import com.sonora.musiclocal.data.local.preferences.MediaContinuityState
import com.sonora.musiclocal.data.local.preferences.PreferencesDataStore
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.RepeatMode
import com.sonora.musiclocal.domain.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Singleton
class PlaybackController @Inject constructor(
  @ApplicationContext private val context: Context,
  private val sleepTimerManager: SleepTimerManager,
  private val audioSessionHolder: AudioSessionHolder,
  private val preferencesDataStore: PreferencesDataStore,
  private val sonoraAudioProcessor: SonoraAudioProcessor,
) {
  companion object {
    private const val EXTRA_SONG_ID = "sonora_song_id"
    private const val CONTINUITY_SAVE_INTERVAL_MS = 5_000L
    private const val MAX_PERSISTED_QUEUE_IDS = 120
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val songRegistry = ConcurrentHashMap<String, Song>()
  @Volatile private var blockedSongIds: Set<Long> = emptySet()

  private var controller: MediaController? = null
  private var connectingJob: Job? = null
  private var progressJob: Job? = null
  private var attachedTextureView: TextureView? = null
  private var lastContinuitySavedAtMs = 0L
  private var lastContinuitySavedPosMs = -1L

  private val _enhancementSettings = MutableStateFlow(AudioEnhancementSettings())
  val enhancementSettings: StateFlow<AudioEnhancementSettings> = _enhancementSettings.asStateFlow()

  private val _activeVideo = MutableStateFlow<MusicVideoItem?>(null)
  val activeVideo: StateFlow<MusicVideoItem?> = _activeVideo.asStateFlow()

  val audioSessionId: StateFlow<Int> = audioSessionHolder.audioSessionId

  private val _coreState = MutableStateFlow(PlaybackState())
  val playbackState: StateFlow<PlaybackState> =
    combine(_coreState, sleepTimerManager.remainingMs) { state, timerRemaining ->
      state.copy(sleepTimerRemainingMs = timerRemaining)
    }.stateIn(
      scope = scope,
      started = SharingStarted.Eagerly,
      initialValue = PlaybackState(),
    )

  private val listener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        syncStateFromPlayer()
        if (isPlaying) {
          startProgressPolling()
        } else {
          stopProgressPolling()
          sonoraAudioProcessor.setEnhancementGains(
            normalizationGain = currentNormalizationGain(),
            crossfadeGain = 1.0f,
          )
          persistContinuityIfNeeded(force = true)
        }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        syncStateFromPlayer()
        persistContinuityIfNeeded(force = true)
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        syncStateFromPlayer()
        if (playbackState == Player.STATE_ENDED) {
          sonoraAudioProcessor.setEnhancementGains(
            normalizationGain = currentNormalizationGain(),
            crossfadeGain = 1.0f,
          )
        }
      }

      override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        syncStateFromPlayer()
      }

      override fun onRepeatModeChanged(repeatMode: Int) {
        syncStateFromPlayer()
      }

      override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        syncStateFromPlayer()
      }
    }

  init {
    scope.launch {
      preferencesDataStore.audioEnhancementSettingsFlow.collect { settings ->
        _enhancementSettings.value = settings
        applyEnhancementToController(settings)
      }
    }
    ensureConnected()
  }

  fun updateBlockedSongIds(blockedIds: Set<Long>) {
    blockedSongIds = blockedIds
    val mc = controller ?: return
    if (mc.mediaItemCount == 0 || blockedIds.isEmpty()) return
    scope.launch {
      var changed = false
      for (index in mc.mediaItemCount - 1 downTo 0) {
        val songId = mc.getMediaItemAt(index).mediaId.toLongOrNull()
        if (songId != null && songId in blockedIds) {
          mc.removeMediaItem(index)
          changed = true
        }
      }
      if (mc.mediaItemCount == 0) {
        mc.stop()
      }
      if (changed) {
        syncStateFromPlayer()
      }
    }
  }

  private suspend fun awaitController(): MediaController {
    controller?.let { return it }
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val built = MediaController.Builder(context, token).buildAsync().await()
    if (controller == null) {
      controller = built
      built.addListener(listener)
      attachedTextureView?.let { view -> built.setVideoTextureView(view) }
      applyEnhancementToController(_enhancementSettings.value)
      syncStateFromPlayer()
      if (built.isPlaying) startProgressPolling()
    }
    return controller!!
  }

  fun ensureConnected() {
    if (controller != null || connectingJob?.isActive == true) return
    connectingJob =
      scope.launch {
        runCatching { awaitController() }
      }
  }

  fun playSongs(songs: List<Song>, startIndex: Int = 0) {
    if (songs.isEmpty()) return
    val targetSong = songs.getOrNull(startIndex)
    val allowedSongs = songs.filter { it.id !in blockedSongIds }
    if (allowedSongs.isEmpty()) return
    val resolvedStartIndex =
      if (targetSong != null && targetSong.id !in blockedSongIds) {
        allowedSongs.indexOfFirst { it.id == targetSong.id }.coerceAtLeast(0)
      } else {
        startIndex.coerceIn(0, allowedSongs.lastIndex)
      }

    _activeVideo.value = null
    allowedSongs.forEach { songRegistry[it.id.toString()] = it }
    scope.launch {
      val mc = awaitController()
      attachedTextureView?.let { view ->
        mc.clearVideoTextureView(view)
        attachedTextureView = null
      }
      val items = allowedSongs.map { it.toMediaItem() }
      mc.setMediaItems(items, resolvedStartIndex, 0L)
      mc.prepare()
      mc.play()
      syncStateFromPlayer()
    }
  }

  /**
   * Plays a local video through Sonora's single existing [PlaybackService] ExoPlayer instance so
   * audio flows directly through `SonoraAudioProcessor` -> `AudioAnalysisEngine` with zero
   * duplicate players or audio sessions.
   */
  fun playVideo(video: MusicVideoItem) {
    val mappedSong =
      Song(
        id = video.stableId,
        title = video.title,
        artist = video.artist,
        album = video.album.ifEmpty { "Vídeo musical" },
        albumId = 0L,
        durationMs = video.durationMs,
        contentUri = video.uri,
        albumArtUri = "",
        folderPath = "",
        folderName = "",
        mimeType = video.videoMimeType.ifEmpty { "video/mp4" },
        sizeBytes = 0L,
        dateAdded = System.currentTimeMillis(),
        trackNumber = 0,
      )
    songRegistry[mappedSong.id.toString()] = mappedSong
    _activeVideo.value = video
    scope.launch {
      val mc = awaitController()
      attachedTextureView?.let { view -> mc.setVideoTextureView(view) }
      mc.setMediaItem(mappedSong.toMediaItem())
      mc.prepare()
      mc.play()
      syncStateFromPlayer()
    }
  }

  fun attachVideoTextureView(view: TextureView?) {
    attachedTextureView = view
    scope.launch {
      val mc = awaitController()
      if (view != null) {
        mc.setVideoTextureView(view)
      } else {
        mc.clearVideoTextureView(null)
      }
    }
  }

  fun detachVideoTextureView(view: TextureView?) {
    if (view != null && attachedTextureView === view) {
      attachedTextureView = null
    }
    val mc = controller ?: return
    mc.clearVideoTextureView(view)
  }

  fun updateActiveVideoMetadata(video: MusicVideoItem) {
    if (_activeVideo.value?.uri == video.uri) {
      _activeVideo.value = video
    }
  }

  fun clearActiveVideo() {
    val videoId = _activeVideo.value?.stableId
    _activeVideo.value = null
    val view = attachedTextureView
    attachedTextureView = null
    val mc = controller ?: return
    if (view != null) {
      mc.clearVideoTextureView(view)
    } else {
      mc.clearVideoTextureView(null)
    }
    if (videoId != null && mc.currentMediaItem?.mediaId?.toLongOrNull() == videoId) {
      mc.pause()
      mc.stop()
      mc.clearMediaItems()
      songRegistry.remove(videoId.toString())
      syncStateFromPlayer()
    }
  }

  fun playNext(song: Song) {
    if (song.id in blockedSongIds) return
    songRegistry[song.id.toString()] = song
    scope.launch {
      val mc = awaitController()
      if (mc.mediaItemCount == 0) {
        mc.setMediaItem(song.toMediaItem())
        mc.prepare()
        mc.play()
      } else {
        val insertIndex = (mc.currentMediaItemIndex + 1).coerceAtMost(mc.mediaItemCount)
        mc.addMediaItem(insertIndex, song.toMediaItem())
      }
      syncStateFromPlayer()
    }
  }

  fun addToQueue(song: Song) {
    if (song.id in blockedSongIds) return
    songRegistry[song.id.toString()] = song
    scope.launch {
      val mc = awaitController()
      if (mc.mediaItemCount == 0) {
        mc.setMediaItem(song.toMediaItem())
        mc.prepare()
        mc.play()
      } else {
        mc.addMediaItem(song.toMediaItem())
      }
      syncStateFromPlayer()
    }
  }

  fun removeFromQueue(index: Int) {
    scope.launch {
      val mc = awaitController()
      if (index in 0 until mc.mediaItemCount) {
        mc.removeMediaItem(index)
        syncStateFromPlayer()
      }
    }
  }

  fun removeSongFromQueueById(songId: Long) {
    val mc = controller ?: return
    if (mc.mediaItemCount == 0) return
    scope.launch {
      var changed = false
      for (index in mc.mediaItemCount - 1 downTo 0) {
        if (mc.getMediaItemAt(index).mediaId.toLongOrNull() == songId) {
          mc.removeMediaItem(index)
          changed = true
        }
      }
      if (mc.mediaItemCount == 0) {
        mc.stop()
      }
      if (changed) syncStateFromPlayer()
    }
  }

  fun moveQueueItem(fromIndex: Int, toIndex: Int) {
    scope.launch {
      val mc = awaitController()
      if (fromIndex in 0 until mc.mediaItemCount && toIndex in 0 until mc.mediaItemCount && fromIndex != toIndex) {
        mc.moveMediaItem(fromIndex, toIndex)
        syncStateFromPlayer()
      }
    }
  }

  fun jumpToQueueIndex(index: Int) {
    scope.launch {
      val mc = awaitController()
      if (index in 0 until mc.mediaItemCount) {
        mc.seekToDefaultPosition(index)
        mc.play()
        syncStateFromPlayer()
      }
    }
  }

  fun clearQueue() {
    scope.launch {
      val mc = awaitController()
      mc.stop()
      mc.clearMediaItems()
      syncStateFromPlayer()
    }
  }

  fun togglePlayPause() {
    scope.launch {
      val mc = awaitController()
      if (mc.isPlaying) {
        mc.pause()
      } else {
        if (mc.playbackState == Player.STATE_IDLE && mc.mediaItemCount > 0) {
          mc.prepare()
        }
        mc.play()
      }
      syncStateFromPlayer()
    }
  }

  fun pauseIfPlaying() {
    scope.launch {
      val mc = controller ?: return@launch
      if (mc.isPlaying) {
        mc.pause()
        syncStateFromPlayer()
      }
    }
  }

  fun seekTo(positionMs: Long) {
    scope.launch {
      val mc = awaitController()
      mc.seekTo(positionMs.coerceAtLeast(0L))
      syncStateFromPlayer()
      persistContinuityIfNeeded(force = true)
    }
  }

  fun skipNext() {
    scope.launch {
      val mc = awaitController()
      if (mc.hasNextMediaItem()) {
        mc.seekToNextMediaItem()
        mc.play()
      }
      syncStateFromPlayer()
    }
  }

  fun skipPrevious() {
    scope.launch {
      val mc = awaitController()
      if (mc.currentPosition > 3_000L || !mc.hasPreviousMediaItem()) {
        mc.seekTo(0L)
      } else {
        mc.seekToPreviousMediaItem()
        mc.play()
      }
      syncStateFromPlayer()
    }
  }

  fun toggleShuffle() {
    scope.launch {
      val mc = awaitController()
      mc.shuffleModeEnabled = !mc.shuffleModeEnabled
      syncStateFromPlayer()
    }
  }

  fun cycleRepeatMode() {
    scope.launch {
      val mc = awaitController()
      val nextRepeat =
        when (mc.repeatMode) {
          Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
          Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
          else -> Player.REPEAT_MODE_OFF
        }
      mc.repeatMode = nextRepeat
      syncStateFromPlayer()
    }
  }

  fun startSleepTimer(minutes: Int) {
    sleepTimerManager.start(minutes) {
      pauseIfPlaying()
    }
  }

  fun cancelSleepTimer() {
    sleepTimerManager.cancel()
  }

  fun updateEnhancementSettings(settings: AudioEnhancementSettings) {
    val clamped = settings.clamped()
    _enhancementSettings.value = clamped
    applyEnhancementToController(clamped)
    scope.launch {
      preferencesDataStore.setAudioEnhancementSettings(clamped)
    }
  }

  fun setPlaybackSpeed(speed: Float) {
    updateEnhancementSettings(_enhancementSettings.value.copy(playbackSpeed = speed))
  }

  fun setGaplessEnabled(enabled: Boolean) {
    updateEnhancementSettings(_enhancementSettings.value.copy(gaplessEnabled = enabled))
  }

  fun setNormalizationEnabled(enabled: Boolean) {
    updateEnhancementSettings(_enhancementSettings.value.copy(normalizationEnabled = enabled))
  }

  fun setCrossfadeMs(crossfadeMs: Int) {
    updateEnhancementSettings(_enhancementSettings.value.copy(crossfadeMs = crossfadeMs))
  }

  fun restoreLastSessionPaused(songs: List<Song>, continuity: MediaContinuityState) {
    if (!continuity.hasResumableTrack || songs.isEmpty()) return
    val byId = songs.associateBy { it.id }
    val queueIds = continuity.queueIds()
    val resolvedQueue =
      if (queueIds.isNotEmpty()) queueIds.mapNotNull { byId[it] }
      else emptyList()
    val finalQueue =
      if (resolvedQueue.isNotEmpty()) resolvedQueue
      else listOfNotNull(byId[continuity.lastSongId])
    if (finalQueue.isEmpty()) return
    val startIdx = finalQueue.indexOfFirst { it.id == continuity.lastSongId }.coerceAtLeast(0)
    finalQueue.forEach { songRegistry[it.id.toString()] = it }
    scope.launch {
      val mc = awaitController()
      if (mc.mediaItemCount > 0 || mc.isPlaying) return@launch
      mc.setMediaItems(finalQueue.map { it.toMediaItem() }, startIdx, continuity.lastPositionMs.coerceAtLeast(0L))
      mc.prepare()
      mc.pause()
      syncStateFromPlayer()
    }
  }

  private fun applyEnhancementToController(settings: AudioEnhancementSettings) {
    val mc = controller
    if (mc != null) {
      mc.playbackParameters = PlaybackParameters(settings.playbackSpeed.coerceIn(0.5f, 2.0f))
    }
    sonoraAudioProcessor.setEnhancementGains(
      normalizationGain = currentNormalizationGain(settings),
      crossfadeGain = 1.0f,
    )
  }

  private fun currentNormalizationGain(
    settings: AudioEnhancementSettings = _enhancementSettings.value,
  ): Float = if (settings.normalizationEnabled) 0.92f else 1.0f

  private fun computeCrossfadeGain(positionMs: Long, durationMs: Long, crossfadeMs: Int): Float {
    if (crossfadeMs <= 0 || durationMs <= crossfadeMs * 2L) return 1.0f
    val halfAngle = (PI * 0.5).toFloat()
    return when {
      positionMs < crossfadeMs -> {
        val t = (positionMs.toFloat() / crossfadeMs.toFloat()).coerceIn(0f, 1f)
        sin(t * halfAngle).coerceIn(0.05f, 1.0f)
      }
      durationMs - positionMs < crossfadeMs -> {
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        val t = (remaining.toFloat() / crossfadeMs.toFloat()).coerceIn(0f, 1f)
        sin(t * halfAngle).coerceIn(0.05f, 1.0f)
      }
      else -> 1.0f
    }
  }

  private fun persistContinuityIfNeeded(force: Boolean) {
    val state = _coreState.value
    val song = state.currentSong ?: return
    if (_activeVideo.value != null) return
    val now = System.currentTimeMillis()
    val pos = state.positionMs.coerceAtLeast(0L)
    if (!force && (now - lastContinuitySavedAtMs) < CONTINUITY_SAVE_INTERVAL_MS && kotlin.math.abs(pos - lastContinuitySavedPosMs) < 1_500L) {
      return
    }
    lastContinuitySavedAtMs = now
    lastContinuitySavedPosMs = pos
    val queueCsv =
      state.queue.take(MAX_PERSISTED_QUEUE_IDS).joinToString(",") { it.id.toString() }
    scope.launch(Dispatchers.IO) {
      preferencesDataStore.saveMediaContinuity(
        MediaContinuityState(
          lastSongId = song.id,
          lastSongUri = song.contentUri,
          lastPositionMs = pos,
          lastDurationMs = state.durationMs.coerceAtLeast(0L),
          lastQueueIdsCsv = queueCsv,
          updatedAtMs = now,
        )
      )
    }
  }

  private fun startProgressPolling() {
    if (progressJob?.isActive == true) return
    progressJob =
      scope.launch {
        while (isActive) {
          val mc = controller
          if (mc == null || !mc.isPlaying) break
          val pos = mc.currentPosition.coerceAtLeast(0L)
          val dur = mc.duration.takeIf { it > 0L } ?: _coreState.value.durationMs
          _coreState.update { current ->
            current.copy(positionMs = pos, durationMs = dur)
          }
          val enh = _enhancementSettings.value
          if (enh.crossfadeMs > 0 && dur > 0L) {
            sonoraAudioProcessor.setEnhancementGains(
              normalizationGain = currentNormalizationGain(enh),
              crossfadeGain = computeCrossfadeGain(pos, dur, enh.crossfadeMs),
            )
          }
          persistContinuityIfNeeded(force = false)
          delay(500L)
        }
      }
  }

  private fun stopProgressPolling() {
    progressJob?.cancel()
    progressJob = null
  }

  private fun syncStateFromPlayer() {
    val mc = controller ?: return
    val count = mc.mediaItemCount
    val queueSongs =
      (0 until count).mapNotNull { idx ->
        val item = mc.getMediaItemAt(idx)
        songRegistry[item.mediaId] ?: item.toFallbackSong()
      }
    val currentIndex = mc.currentMediaItemIndex.takeIf { it in queueSongs.indices } ?: -1
    val currentSong = queueSongs.getOrNull(currentIndex)
    val duration =
      mc.duration.takeIf { it > 0L } ?: currentSong?.durationMs ?: 0L
    val repeatMode =
      when (mc.repeatMode) {
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        else -> RepeatMode.OFF
      }

    val currentVideoId = _activeVideo.value?.stableId
    if (currentVideoId != null && currentSong?.id != null && currentSong.id != currentVideoId) {
      _activeVideo.value = null
    }

    _coreState.update {
      it.copy(
        currentSong = currentSong,
        queue = queueSongs,
        currentIndex = currentIndex,
        isPlaying = mc.isPlaying,
        positionMs = mc.currentPosition.coerceAtLeast(0L),
        durationMs = duration,
        shuffleEnabled = mc.shuffleModeEnabled,
        repeatMode = repeatMode,
      )
    }
  }

  private fun Song.toMediaItem(): MediaItem {
    val extras = Bundle().apply { putLong(EXTRA_SONG_ID, id) }
    val metadata =
      MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(Uri.parse(albumArtUri))
        .setExtras(extras)
        .build()
    return MediaItem.Builder()
      .setMediaId(id.toString())
      .setUri(Uri.parse(contentUri))
      .setMediaMetadata(metadata)
      .build()
  }

  private fun MediaItem.toFallbackSong(): Song? {
    val songId = mediaId.toLongOrNull() ?: return null
    val meta = mediaMetadata
    return Song(
      id = songId,
      title = meta.title?.toString().orEmpty().ifEmpty { "Pista $songId" },
      artist = meta.artist?.toString().orEmpty().ifEmpty { "Artista desconocido" },
      album = meta.albumTitle?.toString().orEmpty().ifEmpty { "Álbum desconocido" },
      albumId = 0L,
      durationMs = 0L,
      contentUri = localConfiguration?.uri?.toString().orEmpty(),
      albumArtUri = meta.artworkUri?.toString().orEmpty(),
      folderPath = "",
      folderName = "",
      mimeType = "",
      sizeBytes = 0L,
      dateAdded = 0L,
      trackNumber = 0,
    )
  }
}
