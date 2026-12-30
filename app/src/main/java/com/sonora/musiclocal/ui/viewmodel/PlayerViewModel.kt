package com.sonora.musiclocal.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonora.musiclocal.data.local.mediastore.LocalAudioImporter
import com.sonora.musiclocal.data.repository.EffectConfigurationRepository
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.EffectFeaturePreset
import com.sonora.musiclocal.domain.model.ImportBatchState
import com.sonora.musiclocal.domain.model.ImportItemProgress
import com.sonora.musiclocal.domain.model.ImportItemStatus
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.OverlayPermissionStatus
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.model.VideoAccessStatus
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.domain.repository.MusicRepository
import com.sonora.musiclocal.domain.repository.SettingsRepository
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.player.EdgeOverlayManager
import com.sonora.musiclocal.player.PlaybackController
import com.sonora.musiclocal.player.TrackAudioConfigManager
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.player.video.MusicVideoClassifier
import com.sonora.musiclocal.ui.theme.DynamicCoverColor
import com.sonora.musiclocal.ui.util.DynamicColorManager
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModifyAudioEditorState(
  val song: Song,
  val amplificationLevel: Int,
  val distortionEnabled: Boolean,
  val distortionIntensity: Int,
  val hasSavedConfig: Boolean,
)

data class PersistedDynamicAppearance(
  val songKey: String? = null,
  val color: DynamicCoverColor? = null,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
  @ApplicationContext private val appContext: Context,
  private val playbackController: PlaybackController,
  private val musicRepository: MusicRepository,
  private val settingsRepository: SettingsRepository,
  private val trackAudioConfigManager: TrackAudioConfigManager,
  private val edgeOverlayManager: EdgeOverlayManager,
  private val effectConfigurationRepository: EffectConfigurationRepository,
  private val dynamicColorManager: DynamicColorManager,
) : ViewModel() {

  val playbackState: StateFlow<PlaybackState> = playbackController.playbackState
  val songAudioConfigs: StateFlow<Map<Long, SongAudioConfig>> =
    trackAudioConfigManager.configsBySongId
  val musicSyncEnabled: StateFlow<Boolean> =
    settingsRepository.musicSyncEnabledFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = false,
    )
  val dynamicUiEnabled: StateFlow<Boolean> =
    settingsRepository.dynamicUiEnabledFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = false,
    )
  val visualizerDisplayMode: StateFlow<VisualizerDisplayMode> = edgeOverlayManager.displayMode
  val overlayPermissionStatus: StateFlow<OverlayPermissionStatus> =
    edgeOverlayManager.permissionStatus
  val isOverlayWindowAttached: StateFlow<Boolean> = edgeOverlayManager.isOverlayWindowAttached
  val selectedVisualizerEffect: StateFlow<VisualizerEffect> = edgeOverlayManager.selectedEffect
  val effectConfigurations: StateFlow<Map<VisualizerEffect, EffectConfiguration>> =
    effectConfigurationRepository.configurations
  val musicVisualizationSettings: StateFlow<MusicVisualizationSettings> =
    settingsRepository.musicVisualizationSettingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = MusicVisualizationSettings.Default,
    )
  val hasAudioSession: StateFlow<Boolean> = edgeOverlayManager.hasAudioSession
  val activeVideo: StateFlow<MusicVideoItem?> = playbackController.activeVideo
  val savedVideos: StateFlow<List<MusicVideoItem>> =
    musicRepository.getSavedVideosFlow().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  private val _videoColorPalette = MutableStateFlow<EdgeVisualPalette?>(null)
  val videoColorPalette: StateFlow<EdgeVisualPalette?> = _videoColorPalette.asStateFlow()

  private val _videoInspectionError = MutableStateFlow<String?>(null)
  val videoInspectionError: StateFlow<String?> = _videoInspectionError.asStateFlow()

  private val _isInspectingVideo = MutableStateFlow(false)
  val isInspectingVideo: StateFlow<Boolean> = _isInspectingVideo.asStateFlow()

  private val _importBatchState = MutableStateFlow(ImportBatchState())
  val importBatchState: StateFlow<ImportBatchState> = _importBatchState.asStateFlow()

  private val _persistedDynamicAppearance = MutableStateFlow(PersistedDynamicAppearance())
  val dynamicCoverColor: StateFlow<DynamicCoverColor?> =
    combine(dynamicUiEnabled, _persistedDynamicAppearance) { enabled, persisted ->
      if (enabled) persisted.color else null
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = null,
    )

  private val _modifyEditor = MutableStateFlow<ModifyAudioEditorState?>(null)
  val modifyEditor: StateFlow<ModifyAudioEditorState?> = _modifyEditor.asStateFlow()

  init {
    viewModelScope.launch {
      playbackState
        .map { it.currentSong?.id }
        .distinctUntilChanged()
        .collect { activeId ->
          val editor = _modifyEditor.value
          if (activeId != null && editor != null && editor.song.id == activeId) {
            trackAudioConfigManager.previewConfigIfActive(
              SongAudioConfig(
                songId = editor.song.id,
                stableUri = editor.song.contentUri,
                amplificationLevel = editor.amplificationLevel,
                distortionEnabled = editor.distortionEnabled,
                distortionIntensity = editor.distortionIntensity,
              )
            )
          }
        }
    }

    // Restore last styled song appearance and track song changes (never reverting when a song ends)
    viewModelScope.launch {
      val savedSeed = settingsRepository.lastDynamicThemeSeedArgbFlow.first()
      val savedKey = settingsRepository.lastDynamicThemeSongKeyFlow.first()
      if (savedSeed != null && _persistedDynamicAppearance.value.color == null) {
        dynamicColorManager.restoreThemeColor(savedKey, savedSeed)
        _persistedDynamicAppearance.value =
          PersistedDynamicAppearance(
            songKey = savedKey,
            color = DynamicCoverColor.fromSeedArgb(savedSeed),
          )
      }

      combine(
        settingsRepository.dynamicUiEnabledFlow,
        playbackState.map { it.currentSong }.distinctUntilChanged(),
      ) { enabled, song ->
        enabled to song
      }.collect { (enabled, song) ->
        edgeOverlayManager.setDynamicUiModeEnabled(enabled)
        if (!enabled || song == null) {
          // Intentionally retain persisted color & aspect when song ends or queue clears
          return@collect
        }

        val songKey = "${song.id}|${song.albumArtUri}"
        val currentPersisted = _persistedDynamicAppearance.value
        if (currentPersisted.songKey == songKey && currentPersisted.color != null) {
          return@collect
        }

        val extracted = dynamicColorManager.resolveThemeColor(songKey, song.albumArtUri)
        _persistedDynamicAppearance.value =
          PersistedDynamicAppearance(songKey = songKey, color = extracted)
        settingsRepository.setLastDynamicThemeAppearance(songKey, extracted.seedArgb)
      }
    }

    // Feed live track progress hints to MusicalTransitionDetector so genuine endings fade cleanly
    viewModelScope.launch {
      playbackState
        .map { it.positionMs to it.durationMs }
        .distinctUntilChanged()
        .collect { (pos, dur) ->
          edgeOverlayManager.updateTrackProgress(pos, dur)
        }
    }

    // Clear Video Color Sync palette immediately when sync is disabled or video closes
    viewModelScope.launch {
      combine(
        musicVisualizationSettings.map { it.videoColorSyncEnabled && it.musicVideosEnabled },
        activeVideo,
      ) { syncAllowed, video -> syncAllowed && video != null && video.isRecognizedMusicVideo }
        .distinctUntilChanged()
        .collect { active ->
          if (!active) {
            _videoColorPalette.value = null
            edgeOverlayManager.setVideoColorSyncPalette(null)
          }
        }
    }
  }

  fun playSongs(songs: List<Song>, startIndex: Int = 0) =
    playbackController.playSongs(songs, startIndex)

  fun playSongOrVideoFromLibrary(songs: List<Song>, startIndex: Int) {
    val target = songs.getOrNull(startIndex) ?: return
    if (target.isVideo) {
      val matched = savedVideos.value.firstOrNull { it.uri == target.contentUri || it.stableId == target.id }
      if (matched != null) {
        playSavedVideo(matched)
      } else {
        _videoInspectionError.value = "El vídeo musical ya no está disponible en la biblioteca."
      }
      return
    }
    val audioOnly = songs.filterNot { it.isVideo }
    val audioIndex = audioOnly.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
    if (audioOnly.isNotEmpty()) {
      playbackController.playSongs(audioOnly, audioIndex)
    }
  }

  fun dismissImportBanner() {
    if (!_importBatchState.value.isRunning) {
      _importBatchState.value = ImportBatchState()
    }
  }

  fun playNext(song: Song) = playbackController.playNext(song)

  fun addToQueue(song: Song) = playbackController.addToQueue(song)

  fun removeFromQueue(index: Int) = playbackController.removeFromQueue(index)

  fun moveQueueItem(fromIndex: Int, toIndex: Int) =
    playbackController.moveQueueItem(fromIndex, toIndex)

  fun jumpToQueueIndex(index: Int) = playbackController.jumpToQueueIndex(index)

  fun clearQueue() = playbackController.clearQueue()

  fun togglePlayPause() = playbackController.togglePlayPause()

  fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

  fun skipNext() = playbackController.skipNext()

  fun skipPrevious() = playbackController.skipPrevious()

  fun toggleShuffle() = playbackController.toggleShuffle()

  fun cycleRepeatMode() = playbackController.cycleRepeatMode()

  fun startSleepTimer(minutes: Int) = playbackController.startSleepTimer(minutes)

  fun cancelSleepTimer() = playbackController.cancelSleepTimer()

  fun openModifyAudio(song: Song) {
    viewModelScope.launch {
      val saved = trackAudioConfigManager.loadConfigForSong(song.id, song.contentUri)
      _modifyEditor.value =
        ModifyAudioEditorState(
          song = song,
          amplificationLevel = saved.amplificationLevel,
          distortionEnabled = saved.distortionEnabled,
          distortionIntensity = saved.distortionIntensity,
          hasSavedConfig = saved.updatedAt > 0L && !saved.isDefault,
        )
    }
  }

  fun updateModifyAmplification(level: Int) {
    val clamped =
      level.coerceIn(
        SongAudioConfig.MIN_AMPLIFICATION_LEVEL,
        SongAudioConfig.MAX_AMPLIFICATION_LEVEL,
      )
    _modifyEditor.update { current ->
      current?.copy(amplificationLevel = clamped)?.also { updated ->
        pushPreviewIfMatching(updated)
      }
    }
  }

  fun updateModifyDistortionEnabled(enabled: Boolean) {
    _modifyEditor.update { current ->
      current?.copy(distortionEnabled = enabled)?.also { updated ->
        pushPreviewIfMatching(updated)
      }
    }
  }

  fun updateModifyDistortionIntensity(intensity: Int) {
    val clamped =
      intensity.coerceIn(
        SongAudioConfig.MIN_DISTORTION_INTENSITY,
        SongAudioConfig.MAX_DISTORTION_INTENSITY,
      )
    _modifyEditor.update { current ->
      current?.copy(distortionIntensity = clamped)?.also { updated ->
        pushPreviewIfMatching(updated)
      }
    }
  }

  fun resetModifyAudioDefaults() {
    _modifyEditor.update { current ->
      current?.copy(
        amplificationLevel = SongAudioConfig.DEFAULT_AMPLIFICATION_LEVEL,
        distortionEnabled = false,
        distortionIntensity = SongAudioConfig.DEFAULT_DISTORTION_INTENSITY,
      )?.also { updated ->
        pushPreviewIfMatching(updated)
      }
    }
  }

  fun togglePlayInModifyAudio() {
    val editor = _modifyEditor.value ?: return
    val currentId = playbackState.value.currentSong?.id
    if (currentId == editor.song.id) {
      pushPreviewIfMatching(editor)
      playbackController.togglePlayPause()
    } else {
      playbackController.playSongs(listOf(editor.song), 0)
    }
  }

  fun saveModifyAudio(onSaved: () -> Unit = {}) {
    val editor = _modifyEditor.value ?: return
    viewModelScope.launch {
      val config =
        SongAudioConfig(
          songId = editor.song.id,
          stableUri = editor.song.contentUri,
          amplificationLevel = editor.amplificationLevel,
          distortionEnabled = editor.distortionEnabled,
          distortionIntensity = editor.distortionIntensity,
          updatedAt = System.currentTimeMillis(),
        )
      trackAudioConfigManager.saveConfig(config)
      _modifyEditor.update { it?.copy(hasSavedConfig = !config.isDefault) }
      onSaved()
    }
  }

  fun closeModifyAudio(revertUnsaved: Boolean = true) {
    val editor = _modifyEditor.value
    _modifyEditor.value = null
    if (revertUnsaved && editor != null) {
      trackAudioConfigManager.revertUnsavedPreview(editor.song.id, editor.song.contentUri)
    }
  }

  fun toggleFavorite(songId: Long) {
    viewModelScope.launch { musicRepository.toggleFavorite(songId) }
  }

  fun toggleMusicSync() {
    val next = !musicSyncEnabled.value
    setMusicSyncEnabled(next)
  }

  fun setMusicSyncEnabled(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setMusicSyncEnabled(enabled) }
  }

  fun toggleDynamicUi() {
    setDynamicUiEnabled(!dynamicUiEnabled.value)
  }

  fun setDynamicUiEnabled(enabled: Boolean) {
    edgeOverlayManager.setDynamicUiModeEnabled(enabled)
    viewModelScope.launch { settingsRepository.setDynamicUiEnabled(enabled) }
  }

  fun setVisualizerObserving(observing: Boolean) {
    edgeOverlayManager.setInternalObserving(observing)
  }

  fun setEffectsPreviewObserving(observing: Boolean) {
    edgeOverlayManager.setPreviewObserving(observing)
  }

  fun setDynamicLightObserving(observing: Boolean) {
    edgeOverlayManager.setDynamicLightObserving(observing)
  }

  fun setSelectedVisualizerEffect(effect: VisualizerEffect) {
    edgeOverlayManager.setSelectedEffect(effect)
  }

  fun toggleEffectFeature(effect: VisualizerEffect, feature: MusicalFeature) {
    effectConfigurationRepository.toggleFeature(effect, feature)
  }

  fun applyEffectPreset(effect: VisualizerEffect, preset: EffectFeaturePreset) {
    if (preset == EffectFeaturePreset.CUSTOM) return
    effectConfigurationRepository.applyFeatures(effect, preset.features)
  }

  fun updateEffectTuning(
    effect: VisualizerEffect,
    intensity: Float? = null,
    glowLevel: Float? = null,
    speedMultiplier: Float? = null,
    verticalAnimationIntensity: Float? = null,
  ) {
    effectConfigurationRepository.updateTuning(
      effect,
      intensity,
      glowLevel,
      speedMultiplier,
      verticalAnimationIntensity,
    )
  }

  fun updateEffectColorMode(
    effect: VisualizerEffect,
    colorMode: com.sonora.musiclocal.domain.model.VisualizerColorMode,
  ) {
    effectConfigurationRepository.updateColorMode(effect, colorMode)
  }

  fun updateEqualizer3DAnimationMode(
    effect: VisualizerEffect,
    mode: com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode,
  ) {
    effectConfigurationRepository.updateEqualizer3DAnimationMode(effect, mode)
  }

  fun resetEffectConfiguration(effect: VisualizerEffect) {
    effectConfigurationRepository.resetEffect(effect)
  }

  fun updateMusicVisualizationSettings(
    transform: (MusicVisualizationSettings) -> MusicVisualizationSettings,
  ) {
    val updated = transform(musicVisualizationSettings.value).clamped()
    viewModelScope.launch {
      settingsRepository.setMusicVisualizationSettings(updated)
    }
    if (!updated.videoColorSyncEnabled) {
      _videoColorPalette.value = null
      edgeOverlayManager.setVideoColorSyncPalette(null)
    }
  }

  fun resetMusicVisualizationSettings() {
    viewModelScope.launch {
      settingsRepository.setMusicVisualizationSettings(MusicVisualizationSettings.Default)
    }
    _videoColorPalette.value = null
    edgeOverlayManager.setVideoColorSyncPalette(null)
  }

  fun openVideoUri(uri: Uri) {
    val settings = musicVisualizationSettings.value
    if (!settings.musicVideosEnabled || !settings.allowCompatibleVideoPlayback) {
      _videoInspectionError.value =
        "Activa «Vídeos musicales» y «Permitir reproducción compatible» en Music Visualization."
      return
    }
    _videoInspectionError.value = null
    _isInspectingVideo.value = true
    _videoColorPalette.value = null
    edgeOverlayManager.setVideoColorSyncPalette(null)
    takePersistableReadPermission(uri)
    viewModelScope.launch {
      val existing = musicRepository.getSavedVideoByUri(uri.toString())
      val inspected =
        if (existing != null && existing.isManualClassification && existing.isAccessible) {
          existing
        } else {
          runCatching {
            MusicVideoClassifier.inspectUri(
              context = appContext,
              uri = uri,
              musicRecognitionEnabled = settings.musicRecognitionEnabled,
              manualConfirmEnabled = settings.manualClassificationConfirmEnabled,
            )
          }.getOrElse { error ->
            _isInspectingVideo.value = false
            _videoInspectionError.value =
              error.localizedMessage ?: "No se pudo leer el vídeo seleccionado."
            return@launch
          }
        }
      musicRepository.saveVideo(inspected)
      _isInspectingVideo.value = false
      playbackController.playVideo(inspected)
    }
  }

  /**
   * Batch imports one or multiple local videos using zero-permission PickMultipleVisualMedia,
   * skipping duplicates/unchanged entries, running two-phase recognition off the main thread,
   * and publishing live progress states.
   */
  fun importVideoUris(uris: List<Uri>, autoPlayFirst: Boolean = false) {
    if (uris.isEmpty()) return
    val settings = musicVisualizationSettings.value
    if (!settings.musicVideosEnabled) {
      _videoInspectionError.value =
        "Activa «Vídeos musicales» en Music Visualization para agregar vídeos."
      return
    }
    _videoInspectionError.value = null
    _isInspectingVideo.value = true
    val distinctUris = uris.distinctBy { it.toString() }
    val initialItems =
      distinctUris.map { uri ->
        ImportItemProgress(
          uri = uri.toString(),
          displayName = uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "Vídeo" },
          status = ImportItemStatus.PENDING,
        )
      }
    _importBatchState.value =
      ImportBatchState(
        isRunning = true,
        label = "Analizando vídeos locales…",
        totalCount = distinctUris.size,
        items = initialItems,
      )

    viewModelScope.launch {
      val toSave = mutableListOf<MusicVideoItem>()
      var importedCount = 0
      var duplicatesSkipped = 0
      var pendingReviewCount = 0
      var errorCount = 0
      var completedCount = 0
      var firstPlayable: MusicVideoItem? = null

      val seenFingerprints = mutableSetOf<String>()

      distinctUris.forEachIndexed { index, uri ->
        val uriStr = uri.toString()
        updateBatchItem(index) { it.copy(status = ImportItemStatus.PROCESSING, message = "Leyendo archivo…") }
        takePersistableReadPermission(uri)

        val existingByUri = musicRepository.getSavedVideoByUri(uriStr)
        if (existingByUri != null && existingByUri.lastAnalyzedAt > 0L) {
          val access = MusicVideoClassifier.checkUriAccessStatus(appContext, uriStr)
          if (access == VideoAccessStatus.AVAILABLE) {
            // Re-link if user manually re-imported a previously removed entry
            if (existingByUri.isRecognizedMusicVideo && (!existingByUri.inVideoLibrary || !existingByUri.inMusicLibrary)) {
              musicRepository.setVideoInVideoLibrary(uriStr, true)
              musicRepository.setVideoInMusicLibrary(uriStr, true)
            }
            if (firstPlayable == null) firstPlayable = existingByUri
            duplicatesSkipped++
            completedCount++
            updateBatchItem(index) {
              it.copy(
                displayName = existingByUri.title.ifBlank { existingByUri.displayName },
                status = ImportItemStatus.IMPORTED,
                message = "Ya analizado (${existingByUri.classification.name.lowercase()})",
                classification = existingByUri.classification,
              )
            }
            _importBatchState.update {
              it.copy(
                completedCount = completedCount,
                duplicatesSkipped = duplicatesSkipped,
              )
            }
            return@forEachIndexed
          }
        }

        updateBatchItem(index) { it.copy(status = ImportItemStatus.RECOGNIZING, message = "Reconociendo contenido…") }
        val item =
          runCatching {
            MusicVideoClassifier.inspectUri(
              context = appContext,
              uri = uri,
              musicRecognitionEnabled = settings.musicRecognitionEnabled,
              manualConfirmEnabled = settings.manualClassificationConfirmEnabled,
            )
          }.getOrNull()

        if (item == null) {
          errorCount++
          completedCount++
          updateBatchItem(index) {
            it.copy(status = ImportItemStatus.ERROR, message = "No se pudo leer el vídeo")
          }
          _importBatchState.update {
            it.copy(completedCount = completedCount, errorCount = errorCount)
          }
          return@forEachIndexed
        }

        // Deduplicate by content fingerprint against DB and current batch
        val fp = item.contentFingerprint
        val dupInBatch = fp.isNotBlank() && !seenFingerprints.add(fp)
        val dupInDb =
          if (fp.isNotBlank() && !dupInBatch) {
            musicRepository.getSavedVideoByFingerprint(fp)?.takeIf { it.uri != item.uri }
          } else null

        if (dupInBatch || dupInDb != null) {
          duplicatesSkipped++
          completedCount++
          updateBatchItem(index) {
            it.copy(
              displayName = item.title.ifBlank { item.displayName },
              status = ImportItemStatus.CLASSIFIED,
              message = "Duplicado omitido",
              classification = item.classification,
            )
          }
          _importBatchState.update {
            it.copy(completedCount = completedCount, duplicatesSkipped = duplicatesSkipped)
          }
          return@forEachIndexed
        }

        updateBatchItem(index) {
          it.copy(
            displayName = item.title.ifBlank { item.displayName },
            status = ImportItemStatus.CLASSIFIED,
            message = item.classificationReason,
            classification = item.classification,
          )
        }

        toSave.add(item)
        if (firstPlayable == null) firstPlayable = item
        if (item.isPendingClassification) pendingReviewCount++
        importedCount++
        completedCount++
        updateBatchItem(index) {
          it.copy(
            status = ImportItemStatus.IMPORTED,
            message =
              when (item.classification) {
                VideoClassification.MUSIC_VIDEO -> "Incorporado a Música y Vídeos musicales"
                VideoClassification.PENDING_CLASSIFICATION -> "Pendiente de confirmación manual"
                VideoClassification.NORMAL_VIDEO -> "Clasificado como no musical"
                VideoClassification.NO_AUDIO_VIDEO -> "Sin pista de audio (no musical)"
              },
            classification = item.classification,
          )
        }
        _importBatchState.update {
          it.copy(
            completedCount = completedCount,
            importedCount = importedCount,
            pendingReviewCount = pendingReviewCount,
          )
        }
      }

      if (toSave.isNotEmpty()) {
        musicRepository.saveVideos(toSave)
        if (autoPlayFirst && settings.allowCompatibleVideoPlayback && firstPlayable != null) {
          _videoColorPalette.value = null
          edgeOverlayManager.setVideoColorSyncPalette(null)
          playbackController.playVideo(firstPlayable!!)
        }
      } else if (duplicatesSkipped == 0 && errorCount > 0) {
        _videoInspectionError.value = "No se pudo leer ninguno de los vídeos seleccionados."
      }

      _importBatchState.update {
        it.copy(
          isRunning = false,
          label =
            buildString {
              append("Importación finalizada: $importedCount nuevos")
              if (duplicatesSkipped > 0) append(" • $duplicatesSkipped duplicados")
              if (pendingReviewCount > 0) append(" • $pendingReviewCount pendientes")
              if (errorCount > 0) append(" • $errorCount errores")
            },
        )
      }
      _isInspectingVideo.value = false
    }
  }

  /**
   * Batch imports multiple local audio files (MP3, FLAC, WAV, M4A, OGG, AAC, OPUS)
   * using zero-permission SAF `OpenMultipleDocuments`, persisting references in Room without
   * copying files.
   */
  fun importAudioUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val distinctUris = uris.distinctBy { it.toString() }
    val initialItems =
      distinctUris.map { uri ->
        ImportItemProgress(
          uri = uri.toString(),
          displayName = uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "Audio" },
          status = ImportItemStatus.PENDING,
        )
      }
    _importBatchState.value =
      ImportBatchState(
        isRunning = true,
        label = "Importando archivos de música…",
        totalCount = distinctUris.size,
        items = initialItems,
      )

    viewModelScope.launch {
      val existingUris = musicRepository.getAllSongContentUris()
      val importedSongs = mutableListOf<Song>()
      var importedCount = 0
      var duplicatesSkipped = 0
      var errorCount = 0
      var completedCount = 0

      distinctUris.forEachIndexed { index, uri ->
        val uriStr = uri.toString()
        updateBatchItem(index) { it.copy(status = ImportItemStatus.PROCESSING, message = "Leyendo metadatos…") }
        takePersistableReadPermission(uri)

        if (uriStr in existingUris) {
          duplicatesSkipped++
          completedCount++
          updateBatchItem(index) {
            it.copy(status = ImportItemStatus.IMPORTED, message = "Ya estaba en tu biblioteca")
          }
          _importBatchState.update {
            it.copy(completedCount = completedCount, duplicatesSkipped = duplicatesSkipped)
          }
          return@forEachIndexed
        }

        val result = LocalAudioImporter.inspectAudioUri(appContext, uri)
        result.fold(
          onSuccess = { song ->
            importedSongs.add(song)
            importedCount++
            completedCount++
            updateBatchItem(index) {
              it.copy(
                displayName = song.title,
                status = ImportItemStatus.IMPORTED,
                message = "Incorporado a Música",
              )
            }
            _importBatchState.update {
              it.copy(completedCount = completedCount, importedCount = importedCount)
            }
          },
          onFailure = { error ->
            errorCount++
            completedCount++
            updateBatchItem(index) {
              it.copy(
                status = ImportItemStatus.ERROR,
                message = error.localizedMessage ?: "Error al leer audio",
              )
            }
            _importBatchState.update {
              it.copy(completedCount = completedCount, errorCount = errorCount)
            }
          },
        )
      }

      if (importedSongs.isNotEmpty()) {
        musicRepository.importSongs(importedSongs)
      }

      _importBatchState.update {
        it.copy(
          isRunning = false,
          label =
            buildString {
              append("Música importada: $importedCount nuevos")
              if (duplicatesSkipped > 0) append(" • $duplicatesSkipped duplicados")
              if (errorCount > 0) append(" • $errorCount errores")
            },
        )
      }
    }
  }

  private fun updateBatchItem(
    index: Int,
    transform: (ImportItemProgress) -> ImportItemProgress,
  ) {
    _importBatchState.update { current ->
      if (index !in current.items.indices) return@update current
      val mutable = current.items.toMutableList()
      mutable[index] = transform(mutable[index])
      current.copy(items = mutable)
    }
  }

  fun manualClassifyVideo(uri: String, target: VideoClassification) {
    viewModelScope.launch {
      val current = musicRepository.getSavedVideoByUri(uri) ?: activeVideo.value?.takeIf { it.uri == uri } ?: return@launch
      val updated = MusicVideoClassifier.applyManualClassification(current, target)
      musicRepository.updateVideoClassification(
        uri = updated.uri,
        classification = updated.classification,
        reason = updated.classificationReason,
        isManual = true,
        inMusic = updated.inMusicLibrary,
        inVideo = updated.inVideoLibrary,
      )
      playbackController.updateActiveVideoMetadata(updated)
      if (!updated.isRecognizedMusicVideo && activeVideo.value?.uri == uri) {
        _videoColorPalette.value = null
        edgeOverlayManager.setVideoColorSyncPalette(null)
      }
    }
  }

  fun playSavedVideo(video: MusicVideoItem) {
    val settings = musicVisualizationSettings.value
    if (!settings.musicVideosEnabled || !settings.allowCompatibleVideoPlayback) {
      _videoInspectionError.value =
        "Activa «Vídeos musicales» y «Permitir reproducción compatible» en Music Visualization."
      return
    }
    _videoInspectionError.value = null
    _videoColorPalette.value = null
    edgeOverlayManager.setVideoColorSyncPalette(null)
    val uri = runCatching { Uri.parse(video.uri) }.getOrNull()
    if (uri == null) {
      _videoInspectionError.value = "La ruta del vídeo guardado no es válida."
      return
    }
    viewModelScope.launch {
      val status = MusicVideoClassifier.checkUriAccessStatus(appContext, video.uri)
      if (status != video.accessStatus) {
        musicRepository.updateVideoAccessStatus(video.uri, status)
      }
      if (status != VideoAccessStatus.AVAILABLE) {
        _videoInspectionError.value = "No se puede abrir: ${status.label}."
        return@launch
      }
      playbackController.playVideo(video.copy(accessStatus = status))
    }
  }

  fun verifyVideoAccessStatuses() {
    viewModelScope.launch {
      val current = savedVideos.value
      for (video in current) {
        val status = MusicVideoClassifier.checkUriAccessStatus(appContext, video.uri)
        if (status != video.accessStatus) {
          musicRepository.updateVideoAccessStatus(video.uri, status)
        }
      }
    }
  }

  /**
   * Independent removal from Vídeos musicales ONLY — never touches `inMusicLibrary` or the original file.
   */
  fun removeVideoFromVideoLibrary(uri: String) {
    if (activeVideo.value?.uri == uri) {
      closeVideoPlayer()
    }
    viewModelScope.launch {
      musicRepository.setVideoInVideoLibrary(uri, false)
    }
  }

  /**
   * Independent removal from Música ONLY — never touches `inVideoLibrary` or the original file.
   */
  fun removeVideoFromMusicLibrary(uri: String) {
    viewModelScope.launch {
      musicRepository.setVideoInMusicLibrary(uri, false)
    }
  }

  /**
   * Removes the database reference completely from Sonora (never deletes the user's file on disk).
   */
  fun removeSavedVideo(uri: String) {
    if (activeVideo.value?.uri == uri) {
      closeVideoPlayer()
    }
    viewModelScope.launch {
      musicRepository.removeSavedVideo(uri)
    }
  }

  private fun takePersistableReadPermission(uri: Uri) {
    runCatching {
      appContext.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION,
      )
    }
  }

  fun closeVideoPlayer() {
    _videoColorPalette.value = null
    edgeOverlayManager.setVideoColorSyncPalette(null)
    _videoInspectionError.value = null
    playbackController.clearActiveVideo()
  }

  fun clearVideoInspectionError() {
    _videoInspectionError.value = null
  }

  fun attachVideoTextureView(view: TextureView?) {
    playbackController.attachVideoTextureView(view)
  }

  fun detachVideoTextureView(view: TextureView?) {
    playbackController.detachVideoTextureView(view)
  }

  fun updateVideoColorPalette(palette: EdgeVisualPalette?) {
    val settings = musicVisualizationSettings.value
    val video = activeVideo.value
    val allowed =
      palette != null &&
        settings.musicVideosEnabled &&
        settings.videoColorSyncEnabled &&
        video != null &&
        video.isRecognizedMusicVideo
    val effective = if (allowed) palette else null
    _videoColorPalette.value = effective
    edgeOverlayManager.setVideoColorSyncPalette(effective)
  }

  fun readVisualizerFrame(out: AudioVisualFrameBuffer) {
    edgeOverlayManager.readVisualizerFrame(out)
  }

  fun readMusicalFeatures(out: MusicalFeatureState) {
    edgeOverlayManager.readMusicalFeatures(out)
  }

  fun refreshOverlayPermission() {
    edgeOverlayManager.refreshPermissionStatus()
  }

  fun openOverlayPermissionSettings(context: Context) {
    edgeOverlayManager.openOverlayPermissionSettings(context)
  }

  fun setVisualizerDisplayMode(mode: VisualizerDisplayMode): Boolean =
    edgeOverlayManager.setDisplayMode(mode)

  fun returnToInternalMode() {
    edgeOverlayManager.returnToInternalMode()
  }

  fun setAppForeground(inForeground: Boolean) {
    edgeOverlayManager.updateAppForeground(inForeground)
  }

  override fun onCleared() {
    edgeOverlayManager.setInternalObserving(false)
    edgeOverlayManager.setPreviewObserving(false)
    edgeOverlayManager.setDynamicLightObserving(false)
    super.onCleared()
  }

  private fun pushPreviewIfMatching(editor: ModifyAudioEditorState) {
    trackAudioConfigManager.previewConfigIfActive(
      SongAudioConfig(
        songId = editor.song.id,
        stableUri = editor.song.contentUri,
        amplificationLevel = editor.amplificationLevel,
        distortionEnabled = editor.distortionEnabled,
        distortionIntensity = editor.distortionIntensity,
      )
    )
  }
}
