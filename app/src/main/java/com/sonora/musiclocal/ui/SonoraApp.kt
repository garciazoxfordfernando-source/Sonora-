package com.sonora.musiclocal.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.musiclocal.domain.model.Playlist
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.system.SonoraSystemManager
import com.sonora.musiclocal.ui.components.AddToPlaylistSheet
import com.sonora.musiclocal.ui.components.CreatePlaylistDialog
import com.sonora.musiclocal.ui.components.EdgeMusicVisualizerOverlay
import com.sonora.musiclocal.ui.components.EffectConfigSheet
import com.sonora.musiclocal.ui.components.HiddenSongsSheet
import com.sonora.musiclocal.ui.components.MiniPlayerBar
import com.sonora.musiclocal.ui.components.MusicalAmbientLightOverlay
import com.sonora.musiclocal.ui.components.PermissionGate
import com.sonora.musiclocal.ui.components.QueueBottomSheet
import com.sonora.musiclocal.ui.components.SleepTimerDialog
import com.sonora.musiclocal.ui.components.SongContextMenuSheet
import com.sonora.musiclocal.ui.components.ThemeSelectorDialog
import com.sonora.musiclocal.ui.components.VisualizerSettingsSheet
import com.sonora.musiclocal.ui.components.hasAudioPermission
import com.sonora.musiclocal.ui.screens.ComponentsSettingsScreen
import com.sonora.musiclocal.ui.screens.FullPlayerScreen
import com.sonora.musiclocal.ui.screens.LibraryScreen
import com.sonora.musiclocal.ui.screens.ModifyAudioScreen
import com.sonora.musiclocal.ui.screens.MusicVideoPlayerScreen
import com.sonora.musiclocal.ui.screens.MusicVisualizationSettingsScreen
import com.sonora.musiclocal.ui.theme.SonoraTheme
import com.sonora.musiclocal.player.video.VideoColorSyncMath
import com.sonora.musiclocal.ui.util.CoverPaletteExtractor
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.viewmodel.LibraryViewModel
import com.sonora.musiclocal.ui.viewmodel.PlayerViewModel

private data class SongMenuTarget(
  val song: Song,
  val playlistId: Long? = null,
)

@Composable
fun SonoraApp(
  libraryViewModel: LibraryViewModel = hiltViewModel(),
  playerViewModel: PlayerViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var permissionGranted by remember { mutableStateOf(hasAudioPermission(context)) }
  var showMusicVisualizationSettings by remember { mutableStateOf(false) }
  var showComponentsSettings by remember { mutableStateOf(false) }

  val sonoraSystemManager =
    remember(context) {
      SonoraSystemManager(context) {
        // Desinstalación durante sesión activa: cerrar vistas de vídeo sin bloquear ni cerrar Sonora
        showMusicVisualizationSettings = false
        playerViewModel.closeVideoPlayer()
        if (libraryViewModel.selectedTab.value == LibraryTab.VIDEOS) {
          libraryViewModel.selectTab(LibraryTab.SONGS)
        }
        Toast.makeText(
          context,
          "Sonora System se desinstaló. Las funciones de vídeo se ocultaron.",
          Toast.LENGTH_LONG,
        ).show()
      }
    }

  DisposableEffect(lifecycleOwner, sonoraSystemManager) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> {
          playerViewModel.setAppForeground(true)
          sonoraSystemManager.startObserving()
        }
        Lifecycle.Event.ON_RESUME -> {
          permissionGranted = hasAudioPermission(context)
          playerViewModel.setAppForeground(true)
          playerViewModel.refreshOverlayPermission()
          playerViewModel.verifyVideoAccessStatuses()
          sonoraSystemManager.refreshStatus()
        }
        Lifecycle.Event.ON_STOP -> {
          playerViewModel.setAppForeground(false)
          sonoraSystemManager.stopObserving()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      playerViewModel.setAppForeground(false)
      sonoraSystemManager.dispose()
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(permissionGranted) {
    if (permissionGranted) {
      libraryViewModel.scanLibrary()
    }
  }

  val themeMode by libraryViewModel.themeMode.collectAsStateWithLifecycle()
  val songs by libraryViewModel.songs.collectAsStateWithLifecycle()
  val searchResults by libraryViewModel.searchResults.collectAsStateWithLifecycle()
  val albums by libraryViewModel.albums.collectAsStateWithLifecycle()
  val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
  val folders by libraryViewModel.folders.collectAsStateWithLifecycle()
  val playlists by libraryViewModel.playlists.collectAsStateWithLifecycle()
  val favoriteSongs by libraryViewModel.favoriteSongs.collectAsStateWithLifecycle()
  val favoriteSongIds by libraryViewModel.favoriteSongIds.collectAsStateWithLifecycle()
  val selectedTab by libraryViewModel.selectedTab.collectAsStateWithLifecycle()
  val searchQuery by libraryViewModel.searchQuery.collectAsStateWithLifecycle()
  val isSearchActive by libraryViewModel.isSearchActive.collectAsStateWithLifecycle()
  val isScanning by libraryViewModel.isScanning.collectAsStateWithLifecycle()
  val detail by libraryViewModel.detail.collectAsStateWithLifecycle()
  val detailSongs by libraryViewModel.detailSongs.collectAsStateWithLifecycle()
  val hideUnknownArtist by libraryViewModel.hideUnknownArtist.collectAsStateWithLifecycle()
  val hiddenSongs by libraryViewModel.hiddenSongs.collectAsStateWithLifecycle()
  val allowedHiddenSongIds by libraryViewModel.allowedHiddenSongIds.collectAsStateWithLifecycle()

  val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
  val songAudioConfigs by playerViewModel.songAudioConfigs.collectAsStateWithLifecycle()
  val modifyEditor by playerViewModel.modifyEditor.collectAsStateWithLifecycle()
  val musicSyncEnabled by playerViewModel.musicSyncEnabled.collectAsStateWithLifecycle()
  val visualizerDisplayMode by playerViewModel.visualizerDisplayMode.collectAsStateWithLifecycle()
  val overlayPermissionStatus by playerViewModel.overlayPermissionStatus.collectAsStateWithLifecycle()
  val selectedVisualizerEffect by playerViewModel.selectedVisualizerEffect.collectAsStateWithLifecycle()
  val effectConfigurations by playerViewModel.effectConfigurations.collectAsStateWithLifecycle()
  val musicVisualizationSettings by playerViewModel.musicVisualizationSettings.collectAsStateWithLifecycle()
  val hasAudioSession by playerViewModel.hasAudioSession.collectAsStateWithLifecycle()
  val activeVideo by playerViewModel.activeVideo.collectAsStateWithLifecycle()
  val savedVideos by playerViewModel.savedVideos.collectAsStateWithLifecycle()
  val videoColorPalette by playerViewModel.videoColorPalette.collectAsStateWithLifecycle()
  val videoInspectionError by playerViewModel.videoInspectionError.collectAsStateWithLifecycle()
  val isInspectingVideo by playerViewModel.isInspectingVideo.collectAsStateWithLifecycle()
  val importBatchState by playerViewModel.importBatchState.collectAsStateWithLifecycle()
  val dynamicUiEnabled by playerViewModel.dynamicUiEnabled.collectAsStateWithLifecycle()
  val dynamicCoverColor by playerViewModel.dynamicCoverColor.collectAsStateWithLifecycle()
  val sonoraSystemReport by sonoraSystemManager.compatibilityReport.collectAsStateWithLifecycle()
  val bundledApkReport by sonoraSystemManager.bundledApkReport.collectAsStateWithLifecycle()
  val sonoraSystemChecking by sonoraSystemManager.isChecking.collectAsStateWithLifecycle()
  val sonoraSystemNotice by sonoraSystemManager.statusNotice.collectAsStateWithLifecycle()
  val systemVideoSession by sonoraSystemManager.videoSession.collectAsStateWithLifecycle()
  val isSonoraSystemAvailable = sonoraSystemReport.canEnableVideoFeatures

  // Si Sonora System no está instalado o no es compatible, regresar de pestaña Vídeos y cerrar vistas exclusivas
  LaunchedEffect(isSonoraSystemAvailable, selectedTab) {
    if (!isSonoraSystemAvailable) {
      if (selectedTab == LibraryTab.VIDEOS) {
        libraryViewModel.selectTab(LibraryTab.SONGS)
      }
      if (showMusicVisualizationSettings) {
        showMusicVisualizationSettings = false
      }
      if (activeVideo != null) {
        playerViewModel.closeVideoPlayer()
      }
    }
  }

  val unifiedReadFeatures: (MusicalFeatureState) -> Unit =
    remember(sonoraSystemManager, playerViewModel) {
      { out ->
        if (!sonoraSystemManager.readVideoAudioFeaturesInto(out)) {
          playerViewModel.readMusicalFeatures(out)
        }
      }
    }

  val officialInstallLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
      when (result.resultCode) {
        Activity.RESULT_OK -> sonoraSystemManager.onInstallFlowResult(isConfirmedOk = true)
        Activity.RESULT_CANCELED -> sonoraSystemManager.onInstallFlowResult(isConfirmedOk = false)
        else -> sonoraSystemManager.onInstallFlowResult(
          isConfirmedOk = false,
          errorDetail = "El instalador oficial no pudo completar la instalación de Sonora System.",
        )
      }
    }

  val installPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) {
      sonoraSystemManager.refreshStatus()
    }

  val officialUninstallLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
      sonoraSystemManager.onUninstallFlowResult(result.resultCode)
    }

  val videoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      if (uri != null) {
        playerViewModel.openVideoUri(uri)
      }
    }

  val multiVideoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
      if (uris.isNotEmpty()) {
        playerViewModel.importVideoUris(uris)
      }
    }

  val multiAudioPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
      if (uris.isNotEmpty()) {
        playerViewModel.importAudioUris(uris)
      }
    }

  val isSelectedRainbowActive =
    (effectConfigurations[selectedVisualizerEffect]?.colorMode
      == com.sonora.musiclocal.domain.model.VisualizerColorMode.MUSICAL_RAINBOW)
  var effectToConfigure by remember { mutableStateOf<VisualizerEffect?>(null) }
  val isConfigSheetRainbowActive =
    effectToConfigure?.let { fx ->
      effectConfigurations[fx]?.colorMode == com.sonora.musiclocal.domain.model.VisualizerColorMode.MUSICAL_RAINBOW
    } == true

  val currentArtUri = playbackState.currentSong?.albumArtUri
  var coverPalette by remember { mutableStateOf(EdgeVisualPalette.DefaultSonoraSync) }
  LaunchedEffect(currentArtUri, musicSyncEnabled, isSelectedRainbowActive, isConfigSheetRainbowActive) {
    if (musicSyncEnabled || isSelectedRainbowActive || isConfigSheetRainbowActive) {
      coverPalette = CoverPaletteExtractor.extractForUri(context, currentArtUri)
    }
  }
  val activeSyncPalette =
    if (musicSyncEnabled || isSelectedRainbowActive) coverPalette
    else EdgeVisualPalette.defaultForEffect(selectedVisualizerEffect)

  val blendedVideoOverridePalette =
    when {
      isSonoraSystemAvailable && systemVideoSession.isPlaying && systemVideoSession.isRecognizedMusicVideo &&
        (musicVisualizationSettings.videoColorSyncEnabled || isSelectedRainbowActive) &&
        systemVideoSession.remotePalette != null -> {
        if (isSelectedRainbowActive) {
          systemVideoSession.remotePalette!!
        } else {
          VideoColorSyncMath.blendPalette(
            originalPalette = activeSyncPalette,
            videoPalette = systemVideoSession.remotePalette!!,
            adaptationIntensity = musicVisualizationSettings.colorAdaptationIntensity,
          )
        }
      }
      isSonoraSystemAvailable &&
        activeVideo != null &&
        activeVideo!!.isRecognizedMusicVideo &&
        musicVisualizationSettings.musicVideosEnabled &&
        (musicVisualizationSettings.videoColorSyncEnabled || isSelectedRainbowActive) &&
        videoColorPalette != null -> {
        if (isSelectedRainbowActive) {
          videoColorPalette!!
        } else {
          VideoColorSyncMath.blendPalette(
            originalPalette = activeSyncPalette,
            videoPalette = videoColorPalette!!,
            adaptationIntensity = musicVisualizationSettings.colorAdaptationIntensity,
          )
        }
      }
      else -> null
    }

  val useDarkTheme =
    when (themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
    }

  var isPlayerExpanded by remember { mutableStateOf(false) }
  var showQueueSheet by remember { mutableStateOf(false) }
  var showHiddenSongsSheet by remember { mutableStateOf(false) }
  var showSleepTimerDialog by remember { mutableStateOf(false) }
  var showThemeDialog by remember { mutableStateOf(false) }
  var showOverlaySettingsSheet by remember { mutableStateOf(false) }
  var showCreatePlaylistDialog by remember { mutableStateOf(false) }
  var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
  var songForPlaylist by remember { mutableStateOf<Song?>(null) }
  var songMenuTarget by remember { mutableStateOf<SongMenuTarget?>(null) }

  SonoraTheme(
    themeMode = themeMode,
    dynamicCoverColor = dynamicCoverColor,
  ) {
    if (!permissionGranted) {
      PermissionGate(
        onPermissionGranted = {
          permissionGranted = true
          libraryViewModel.scanLibrary()
        }
      )
    } else {
      Box(modifier = Modifier.fillMaxSize()) {
        LibraryScreen(
          songs = songs,
          searchResults = searchResults,
          albums = albums,
          artists = artists,
          folders = folders,
          playlists = playlists,
          favoriteSongs = favoriteSongs,
          favoriteSongIds = favoriteSongIds,
          selectedTab = selectedTab,
          searchQuery = searchQuery,
          isSearchActive = isSearchActive,
          isScanning = isScanning,
          detail = detail,
          detailSongs = detailSongs,
          currentSongId = playbackState.currentSong?.id,
          sleepTimerActive = playbackState.sleepTimerRemainingMs != null,
          hasMiniPlayer = playbackState.currentSong != null,
          hideUnknownArtist = hideUnknownArtist,
          hiddenSongsCount = hiddenSongs.size,
          onSelectTab = libraryViewModel::selectTab,
          onSetSearchActive = libraryViewModel::setSearchActive,
          onSearchQueryChange = libraryViewModel::updateSearchQuery,
          onRescan = libraryViewModel::scanLibrary,
          onOpenDetail = libraryViewModel::openDetail,
          onCloseDetail = libraryViewModel::closeDetail,
          onPlaySongs = playerViewModel::playSongOrVideoFromLibrary,
          onShufflePlay = { list ->
            val audioOnly = list.filterNot { it.isVideo }
            if (audioOnly.isNotEmpty()) {
              val shuffled = audioOnly.shuffled()
              playerViewModel.playSongs(shuffled, 0)
            }
          },
          onToggleFavorite = libraryViewModel::toggleFavorite,
          onOpenSongMenu = { song, playlistId ->
            songMenuTarget = SongMenuTarget(song = song, playlistId = playlistId)
          },
          onRequestCreatePlaylist = { showCreatePlaylistDialog = true },
          onRequestRenamePlaylist = { playlist -> playlistToRename = playlist },
          onDeletePlaylist = libraryViewModel::deletePlaylist,
          onOpenSleepTimer = { showSleepTimerDialog = true },
          onOpenThemeSelector = { showThemeDialog = true },
          onOpenOverlaySettings = {
            playerViewModel.refreshOverlayPermission()
            showOverlaySettingsSheet = true
          },
          onOpenMusicVisualization = { showMusicVisualizationSettings = true },
          onOpenComponentsSettings = { showComponentsSettings = true },
          isSonoraSystemAvailable = isSonoraSystemAvailable,
          onToggleHideUnknownArtist = libraryViewModel::setHideUnknownArtist,
          onOpenHiddenSongs = { showHiddenSongsSheet = true },
          dynamicUiEnabled = dynamicUiEnabled,
          onToggleDynamicUi = playerViewModel::setDynamicUiEnabled,
          selectedEffect = selectedVisualizerEffect,
          effectConfigurations = effectConfigurations,
          lightingSettings = musicVisualizationSettings,
          isPlaying = playbackState.isPlaying || (isSonoraSystemAvailable && systemVideoSession.isPlaying),
          musicSyncEnabled = musicSyncEnabled,
          activeSyncPalette = activeSyncPalette,
          visualizerDisplayMode = visualizerDisplayMode,
          onSelectEffect = playerViewModel::setSelectedVisualizerEffect,
          onConfigureEffect = { effectToConfigure = it },
          onToggleMusicSync = playerViewModel::toggleMusicSync,
          onPreviewObservingChanged = playerViewModel::setEffectsPreviewObserving,
          onReadVisualizerFrame = playerViewModel::readVisualizerFrame,
          onReadMusicalFeatures = unifiedReadFeatures,
          savedVideos = savedVideos,
          isInspectingVideo = isInspectingVideo,
          onAddVideos = {
            multiVideoPickerLauncher.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
          },
          onPlaySavedVideo = playerViewModel::playSavedVideo,
          onRemoveSavedVideo = { uri ->
            playerViewModel.removeVideoFromVideoLibrary(uri)
            Toast.makeText(
              context,
              "Quitado de Vídeos musicales (sigue en Música si está vinculado)",
              Toast.LENGTH_SHORT,
            ).show()
          },
          onManualClassifyVideo = playerViewModel::manualClassifyVideo,
          importBatchState = importBatchState,
          onDismissImportBanner = playerViewModel::dismissImportBanner,
          onImportAudio = {
            multiAudioPickerLauncher.launch(
              arrayOf(
                "audio/*",
                "audio/mpeg",
                "audio/flac",
                "audio/wav",
                "audio/mp4",
                "audio/ogg",
                "audio/aac",
                "audio/opus",
              )
            )
          },
        )

        AnimatedVisibility(
          visible =
            playbackState.currentSong != null &&
              !isPlayerExpanded &&
              modifyEditor == null &&
              !showMusicVisualizationSettings &&
              !showComponentsSettings &&
              activeVideo == null,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
          modifier = Modifier.align(Alignment.BottomCenter),
        ) {
          MiniPlayerBar(
            playbackState = playbackState,
            onExpand = { isPlayerExpanded = true },
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onSkipNext = playerViewModel::skipNext,
            onOpenQueue = { showQueueSheet = true },
          )
        }

        AnimatedVisibility(
          visible = isPlayerExpanded && playbackState.currentSong != null && modifyEditor == null,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          FullPlayerScreen(
            playbackState = playbackState,
            isFavorite = playbackState.currentSong?.id in favoriteSongIds,
            musicSyncEnabled = musicSyncEnabled,
            activeSyncPalette = activeSyncPalette,
            onToggleMusicSync = playerViewModel::toggleMusicSync,
            onCollapse = { isPlayerExpanded = false },
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onSeekTo = playerViewModel::seekTo,
            onSkipNext = playerViewModel::skipNext,
            onSkipPrevious = playerViewModel::skipPrevious,
            onToggleShuffle = playerViewModel::toggleShuffle,
            onCycleRepeat = playerViewModel::cycleRepeatMode,
            onToggleFavorite = playerViewModel::toggleFavorite,
            onOpenQueue = { showQueueSheet = true },
            onOpenSleepTimer = { showSleepTimerDialog = true },
            onOpenOverlaySettings = {
              playerViewModel.refreshOverlayPermission()
              showOverlaySettingsSheet = true
            },
            onAddToPlaylist = { song -> songForPlaylist = song },
          )
        }

        AnimatedVisibility(
          visible = modifyEditor != null,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          modifyEditor?.let { editor ->
            ModifyAudioScreen(
              song = editor.song,
              amplificationLevel = editor.amplificationLevel,
              distortionEnabled = editor.distortionEnabled,
              distortionIntensity = editor.distortionIntensity,
              hasSavedConfig = editor.hasSavedConfig,
              playbackState = playbackState,
              onAmplificationChange = playerViewModel::updateModifyAmplification,
              onDistortionEnabledChange = playerViewModel::updateModifyDistortionEnabled,
              onDistortionIntensityChange = playerViewModel::updateModifyDistortionIntensity,
              onTogglePlaySong = playerViewModel::togglePlayInModifyAudio,
              onSeekTo = playerViewModel::seekTo,
              onResetDefaults = playerViewModel::resetModifyAudioDefaults,
              onSave = {
                playerViewModel.saveModifyAudio {
                  Toast.makeText(
                    context,
                    "Ajustes de audio guardados para ${editor.song.title}",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              },
              onBack = { playerViewModel.closeModifyAudio(revertUnsaved = true) },
            )
          }
        }

        AnimatedVisibility(
          visible = showComponentsSettings,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          ComponentsSettingsScreen(
            report = sonoraSystemReport,
            bundledApkReport = bundledApkReport,
            isChecking = sonoraSystemChecking,
            statusNotice = sonoraSystemNotice,
            isVideoPlaybackActive = systemVideoSession.isPlaying,
            onCheckStatus = {
              sonoraSystemManager.clearStatusNotice()
              sonoraSystemManager.refreshStatus()
            },
            onInstallOrUpdate = {
              val intent = sonoraSystemManager.prepareBundledInstallIntent()
              if (intent != null) {
                runCatching { officialInstallLauncher.launch(intent) }.onFailure {
                  sonoraSystemManager.onInstallFlowResult(
                    isConfirmedOk = false,
                    errorDetail = "No se pudo abrir el instalador oficial de Android.",
                  )
                }
              } else {
                sonoraSystemManager.onInstallFlowResult(
                  isConfirmedOk = false,
                  errorDetail = "El APK integrado en assets/Assistant Sonora/SonoraSystem.apk no está listo para instalar.",
                )
              }
            },
            onRequestInstallPermission = {
              runCatching {
                installPermissionLauncher.launch(
                  sonoraSystemManager.createUnknownSourcesPermissionIntent()
                )
              }.onFailure {
                Toast.makeText(
                  context,
                  "Abre Ajustes → Aplicaciones → Sonora → Instalar apps desconocidas.",
                  Toast.LENGTH_LONG,
                ).show()
              }
            },
            onUninstall = {
              runCatching {
                officialUninstallLauncher.launch(SonoraSystemManager.createUninstallIntent())
              }.recoverCatching {
                officialUninstallLauncher.launch(SonoraSystemManager.createAppDetailsSettingsIntent())
              }.onFailure {
                Toast.makeText(
                  context,
                  "No se pudo abrir el diálogo de desinstalación de Android.",
                  Toast.LENGTH_SHORT,
                ).show()
              }
            },
            onOpenSystemVideoLibrary = {
              if (!sonoraSystemManager.openSystemVideoLibrary()) {
                Toast.makeText(
                  context,
                  "Sonora System no respondió. Verifica la instalación.",
                  Toast.LENGTH_SHORT,
                ).show()
              }
            },
            onBack = { showComponentsSettings = false },
          )
        }

        AnimatedVisibility(
          visible = isSonoraSystemAvailable && showMusicVisualizationSettings && activeVideo == null && !showComponentsSettings,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          MusicVisualizationSettingsScreen(
            settings = musicVisualizationSettings,
            isPlaying = playbackState.isPlaying || systemVideoSession.isPlaying,
            isInspectingVideo = isInspectingVideo,
            videoError = videoInspectionError,
            videoColorPalette = videoColorPalette,
            effectConfigurations = effectConfigurations,
            onUpdateSettings = playerViewModel::updateMusicVisualizationSettings,
            onResetDefaults = playerViewModel::resetMusicVisualizationSettings,
            onPickVideo = {
              videoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
              )
            },
            onDismissVideoError = playerViewModel::clearVideoInspectionError,
            onReadFeatures = unifiedReadFeatures,
            onBack = { showMusicVisualizationSettings = false },
            selectedEffect = selectedVisualizerEffect,
            onSelectEffect = playerViewModel::setSelectedVisualizerEffect,
          )
        }

        AnimatedVisibility(
          visible = isSonoraSystemAvailable && activeVideo != null,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          activeVideo?.let { video ->
            MusicVideoPlayerScreen(
              video = video,
              playbackState = playbackState,
              settings = musicVisualizationSettings,
              onAttachTextureView = playerViewModel::attachVideoTextureView,
              onDetachTextureView = playerViewModel::detachVideoTextureView,
              onSampledPalette = playerViewModel::updateVideoColorPalette,
              onTogglePlayPause = playerViewModel::togglePlayPause,
              onSeekTo = playerViewModel::seekTo,
              onToggleReactiveLighting = {
                playerViewModel.updateMusicVisualizationSettings {
                  it.copy(reactiveLightingEnabled = !it.reactiveLightingEnabled)
                }
              },
              onToggleVideoColorSync = {
                playerViewModel.updateMusicVisualizationSettings {
                  it.copy(videoColorSyncEnabled = !it.videoColorSyncEnabled)
                }
              },
              onPickAnotherVideo = {
                videoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
              },
              onOpenVisualizationSettings = {
                showMusicVisualizationSettings = true
                playerViewModel.closeVideoPlayer()
              },
              onClose = playerViewModel::closeVideoPlayer,
              selectedEffect = selectedVisualizerEffect,
              onSelectEffect = playerViewModel::setSelectedVisualizerEffect,
              onManualClassify = { target ->
                playerViewModel.manualClassifyVideo(video.uri, target)
              },
              isMusicalRainbowActive = isSelectedRainbowActive,
            )
          }
        }

        // Single subtle Material 3 You musical light (only active when Dynamic UI mode is enabled)
        MusicalAmbientLightOverlay(
          isEnabled = dynamicUiEnabled && dynamicCoverColor != null && activeVideo == null,
          isPlaying = playbackState.isPlaying,
          lightColor = dynamicCoverColor?.lightColor ?: MaterialTheme.colorScheme.primary,
          darkTheme = useDarkTheme,
          onObservingChanged = playerViewModel::setDynamicLightObserving,
          onReadFrame = playerViewModel::readVisualizerFrame,
        )

        // Continuous rounded edge visualizer — INDEPENDENT of Dynamic UI theme toggle!
        // For local videos, ONLY activates automatically for recognized MUSIC_VIDEO items.
        val activeEffectConfig =
          effectConfigurations[selectedVisualizerEffect]
            ?: EffectConfiguration.defaultFor(selectedVisualizerEffect)
        val edgeVisualizerAllowedForCurrentMedia =
          when {
            isSonoraSystemAvailable && systemVideoSession.isPlaying && systemVideoSession.isRecognizedMusicVideo -> true
            isSonoraSystemAvailable && activeVideo != null ->
              activeVideo!!.isRecognizedMusicVideo && musicVisualizationSettings.musicVideosEnabled
            else -> playbackState.currentSong != null
          }
        EdgeMusicVisualizerOverlay(
          isVisible = edgeVisualizerAllowedForCurrentMedia,
          isPlaying = playbackState.isPlaying || (isSonoraSystemAvailable && systemVideoSession.isPlaying),
          syncEnabled = musicSyncEnabled,
          coverPalette = coverPalette,
          effect = selectedVisualizerEffect,
          effectConfig = activeEffectConfig,
          lightingSettings = musicVisualizationSettings,
          hasAudioSession = hasAudioSession || playbackState.isPlaying || (isSonoraSystemAvailable && systemVideoSession.isPlaying),
          overridePalette = blendedVideoOverridePalette,
          onObservingChanged = playerViewModel::setVisualizerObserving,
          onReadFeatures = unifiedReadFeatures,
        )
      }

      effectToConfigure?.let { targetEffect ->
        val targetConfig =
          effectConfigurations[targetEffect] ?: EffectConfiguration.defaultFor(targetEffect)
        val sheetSourcePalette =
          blendedVideoOverridePalette
            ?: if (targetConfig.colorMode == com.sonora.musiclocal.domain.model.VisualizerColorMode.MUSICAL_RAINBOW) {
              coverPalette
            } else {
              activeSyncPalette
            }
        EffectConfigSheet(
          effect = targetEffect,
          config = targetConfig,
          isPlaying = playbackState.isPlaying || (isSonoraSystemAvailable && systemVideoSession.isPlaying),
          syncEnabled = musicSyncEnabled,
          activePalette = sheetSourcePalette,
          lightingSettings = musicVisualizationSettings,
          onToggleFeature = { feature ->
            playerViewModel.toggleEffectFeature(targetEffect, feature)
          },
          onApplyPreset = { preset ->
            playerViewModel.applyEffectPreset(targetEffect, preset)
          },
          onUpdateTuning = { intensity, glow, speed, vertical ->
            playerViewModel.updateEffectTuning(targetEffect, intensity, glow, speed, vertical)
          },
          onUpdateColorMode = { colorMode ->
            playerViewModel.updateEffectColorMode(targetEffect, colorMode)
          },
          onUpdateEqualizer3DAnimationMode = { animMode ->
            playerViewModel.updateEqualizer3DAnimationMode(targetEffect, animMode)
          },
          onResetDefaults = {
            playerViewModel.resetEffectConfiguration(targetEffect)
          },
          onReadFeatures = unifiedReadFeatures,
          onDismiss = { effectToConfigure = null },
        )
      }

      songMenuTarget?.let { target ->
        val savedCfg = songAudioConfigs[target.song.id]
        val hasCustomAudio = savedCfg != null && !savedCfg.isDefault
        val deleteLabel =
          if (target.playlistId != null) "Eliminar de esta playlist" else "Eliminar"

        SongContextMenuSheet(
          song = target.song,
          hasCustomAudioConfig = hasCustomAudio,
          deleteLabel = deleteLabel,
          onPlayNow = { playerViewModel.playSongOrVideoFromLibrary(listOf(target.song), 0) },
          onPlayNext = { playerViewModel.playNext(target.song) },
          onAddToQueue = { playerViewModel.addToQueue(target.song) },
          onAddToPlaylist = { songForPlaylist = target.song },
          onDelete = {
            val playlistId = target.playlistId
            if (playlistId != null) {
              libraryViewModel.removeSongFromPlaylist(playlistId, target.song.id)
            } else {
              libraryViewModel.removeSongOrVideoFromMusicLibrary(target.song)
              Toast.makeText(
                context,
                if (target.song.isVideo) "Quitado de Música (sigue en Vídeos musicales)"
                else "Canción quitada de Sonora (archivo original intacto)",
                Toast.LENGTH_SHORT,
              ).show()
            }
          },
          onModifyAudio = { playerViewModel.openModifyAudio(target.song) },
          onDismiss = { songMenuTarget = null },
        )
      }

      if (showHiddenSongsSheet) {
        HiddenSongsSheet(
          hideUnknownArtist = hideUnknownArtist,
          hiddenSongs = hiddenSongs,
          allowedHiddenIds = allowedHiddenSongIds,
          onToggleHideUnknownArtist = libraryViewModel::setHideUnknownArtist,
          onSetSongAllowed = libraryViewModel::setHiddenSongAllowed,
          onDismiss = { showHiddenSongsSheet = false },
        )
      }

      if (showQueueSheet) {
        QueueBottomSheet(
          playbackState = playbackState,
          onDismiss = { showQueueSheet = false },
          onJumpToIndex = playerViewModel::jumpToQueueIndex,
          onMoveItem = playerViewModel::moveQueueItem,
          onRemoveItem = playerViewModel::removeFromQueue,
          onClearQueue = {
            playerViewModel.clearQueue()
            isPlayerExpanded = false
          },
        )
      }

      if (showSleepTimerDialog) {
        SleepTimerDialog(
          remainingMs = playbackState.sleepTimerRemainingMs,
          onStartTimer = playerViewModel::startSleepTimer,
          onCancelTimer = playerViewModel::cancelSleepTimer,
          onDismiss = { showSleepTimerDialog = false },
        )
      }

      if (showThemeDialog) {
        ThemeSelectorDialog(
          currentMode = themeMode,
          onSelectMode = libraryViewModel::setThemeMode,
          onDismiss = { showThemeDialog = false },
          dynamicUiEnabled = dynamicUiEnabled,
          onToggleDynamicUi = playerViewModel::setDynamicUiEnabled,
        )
      }

      if (showOverlaySettingsSheet) {
        VisualizerSettingsSheet(
          displayMode = visualizerDisplayMode,
          permissionStatus = overlayPermissionStatus,
          musicSyncEnabled = musicSyncEnabled,
          activeSyncPalette = activeSyncPalette,
          selectedEffect = selectedVisualizerEffect,
          onSelectMode = playerViewModel::setVisualizerDisplayMode,
          onToggleMusicSync = playerViewModel::toggleMusicSync,
          onRequestOverlayPermission = {
            playerViewModel.openOverlayPermissionSettings(context)
          },
          onReturnToInternal = playerViewModel::returnToInternalMode,
          onOpenMusicVisualization = { showMusicVisualizationSettings = true },
          onDismiss = { showOverlaySettingsSheet = false },
        )
      }

      if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
          onConfirm = { name -> libraryViewModel.createPlaylist(name) },
          onDismiss = { showCreatePlaylistDialog = false },
        )
      }

      playlistToRename?.let { target ->
        CreatePlaylistDialog(
          initialName = target.name,
          title = "Renombrar playlist",
          confirmLabel = "Guardar",
          onConfirm = { newName -> libraryViewModel.renamePlaylist(target.id, newName) },
          onDismiss = { playlistToRename = null },
        )
      }

      songForPlaylist?.let { targetSong ->
        AddToPlaylistSheet(
          playlists = playlists,
          onSelectPlaylist = { playlist ->
            libraryViewModel.addSongToPlaylist(playlist.id, targetSong.id)
          },
          onCreatePlaylistClick = {
            songForPlaylist = null
            showCreatePlaylistDialog = true
          },
          onDismiss = { songForPlaylist = null },
        )
      }
    }
  }
}
