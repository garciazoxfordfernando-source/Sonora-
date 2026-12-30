package com.sonora.musiclocal.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import com.sonora.musiclocal.data.repository.EffectConfigurationRepository
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.OverlayPermissionStatus
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.domain.repository.SettingsRepository
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.util.CoverPaletteExtractor
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coordinates Sonora's single continuous optional system overlay (`TYPE_APPLICATION_OVERLAY`)
 * AND keeps its lifecycle completely decoupled from Dynamic UI theme toggles!
 *
 * Fixes:
 * - Toggling Dynamic UI NEVER destroys, detaches, pauses, or resets the overlay or its analysis.
 * - Switching effects cross-fades cleanly in-place inside the same single window.
 * - Per-effect feature configurations sync immediately across preview, in-app, and overlay.
 * - Never uses microphone, AudioPlaybackCapture, or multiple overlay windows.
 */
@Singleton
class EdgeOverlayManager @Inject constructor(
  @ApplicationContext private val context: Context,
  private val settingsRepository: SettingsRepository,
  private val visualizerAnalyzer: AudioVisualizerAnalyzer,
  private val effectConfigurationRepository: EffectConfigurationRepository,
  private val audioSessionHolder: AudioSessionHolder,
) {
  companion object {
    private const val PERMISSION_WATCH_INTERVAL_MS = 2_500L

    fun resolvePermissionStatus(
      hasPermission: Boolean,
      everGranted: Boolean,
      awaitingAuthorization: Boolean,
      displayMode: VisualizerDisplayMode,
    ): OverlayPermissionStatus =
      when {
        !hasPermission && awaitingAuthorization -> OverlayPermissionStatus.AWAITING_AUTHORIZATION
        !hasPermission && everGranted -> OverlayPermissionStatus.REVOKED
        !hasPermission -> OverlayPermissionStatus.NOT_GRANTED
        displayMode == VisualizerDisplayMode.OVERLAY -> OverlayPermissionStatus.ACTIVE
        else -> OverlayPermissionStatus.GRANTED
      }

    /**
     * Pure attachment rule.
     * IMPORTANT: `dynamicUiModeEnabled` intentionally does NOT suppress or destroy the overlay!
     * Dynamic UI theme and the continuous edge overlay maintain strictly independent states.
     */
    fun shouldAttachWindow(
      isAppInForeground: Boolean,
      displayMode: VisualizerDisplayMode,
      isPlaying: Boolean,
      hasPermission: Boolean,
      @Suppress("UNUSED_PARAMETER") dynamicUiModeEnabled: Boolean = false,
    ): Boolean =
      !isAppInForeground &&
        displayMode == VisualizerDisplayMode.OVERLAY &&
        isPlaying &&
        hasPermission
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mainHandler = Handler(Looper.getMainLooper())
  private val windowManager: WindowManager? =
    runCatching { context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager }.getOrNull()

  private val _displayMode = MutableStateFlow(VisualizerDisplayMode.INTERNAL)
  val displayMode: StateFlow<VisualizerDisplayMode> = _displayMode.asStateFlow()

  private val _permissionStatus = MutableStateFlow(OverlayPermissionStatus.NOT_GRANTED)
  val permissionStatus: StateFlow<OverlayPermissionStatus> = _permissionStatus.asStateFlow()

  private val _isOverlayWindowAttached = MutableStateFlow(false)
  val isOverlayWindowAttached: StateFlow<Boolean> = _isOverlayWindowAttached.asStateFlow()

  private val _selectedEffect = MutableStateFlow(VisualizerEffect.EQUALIZER)
  val selectedEffect: StateFlow<VisualizerEffect> = _selectedEffect.asStateFlow()

  val effectConfigurations: StateFlow<Map<VisualizerEffect, EffectConfiguration>> =
    effectConfigurationRepository.configurations

  private val _musicVisualizationSettings = MutableStateFlow(MusicVisualizationSettings.Default)
  val musicVisualizationSettings: StateFlow<MusicVisualizationSettings> =
    _musicVisualizationSettings.asStateFlow()

  private val _hasAudioSession = MutableStateFlow(false)
  val hasAudioSession: StateFlow<Boolean> = _hasAudioSession.asStateFlow()

  @Volatile private var everGranted: Boolean = false
  @Volatile private var awaitingAuthorization: Boolean = false
  @Volatile private var isAppInForeground: Boolean = true
  @Volatile private var isPlaying: Boolean = false
  @Volatile private var musicSyncEnabled: Boolean = false
  @Volatile private var dynamicUiModeEnabled: Boolean = false
  @Volatile private var currentArtworkUri: String? = null
  @Volatile private var currentCoverPalette: EdgeVisualPalette = EdgeVisualPalette.DefaultSonoraSync
  @Volatile private var currentVideoSyncPalette: EdgeVisualPalette? = null

  private var overlayView: EdgeOverlayView? = null
  private var paletteJob: Job? = null
  private var permissionWatchJob: Job? = null

  init {
    refreshPermissionStatusInternal(clearAwaiting = false)

    scope.launch {
      combine(
        settingsRepository.visualizerDisplayModeFlow,
        settingsRepository.overlayEverGrantedFlow,
        settingsRepository.musicSyncEnabledFlow,
        settingsRepository.selectedVisualizerEffectFlow,
        effectConfigurationRepository.configurations,
      ) { mode, wasGranted, sync, effect, configs ->
        OverlayStateBundle(mode, wasGranted, sync, effect, configs[effect] ?: EffectConfiguration.defaultFor(effect))
      }.collect { bundle ->
        _displayMode.value = bundle.mode
        everGranted = bundle.wasGranted
        musicSyncEnabled = bundle.sync
        _selectedEffect.value = bundle.effect
        overlayView?.setEffectAndConfig(
          effect = bundle.effect,
          config = bundle.activeConfig,
          snapImmediately = false,
        )
        refreshPermissionStatusInternal(clearAwaiting = false)
        refreshPaletteAsync()
        syncWindowAttachment()
      }
    }

    scope.launch {
      settingsRepository.musicVisualizationSettingsFlow.collect { mvSettings ->
        _musicVisualizationSettings.value = mvSettings
        overlayView?.setLightingSettings(mvSettings)
        if (!mvSettings.videoColorSyncEnabled && currentVideoSyncPalette != null) {
          currentVideoSyncPalette = null
          overlayView?.setVideoSyncPalette(null)
        }
      }
    }

    scope.launch {
      audioSessionHolder.audioSessionId.collect { sessionId ->
        val valid = sessionId > 0
        _hasAudioSession.value = valid
        overlayView?.setHasAudioSession(valid)
      }
    }
  }

  private data class OverlayStateBundle(
    val mode: VisualizerDisplayMode,
    val wasGranted: Boolean,
    val sync: Boolean,
    val effect: VisualizerEffect,
    val activeConfig: EffectConfiguration,
  )

  fun canDrawOverlays(): Boolean =
    runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

  fun refreshPermissionStatus() {
    refreshPermissionStatusInternal(clearAwaiting = true)
    syncWindowAttachment()
  }

  private fun refreshPermissionStatusInternal(clearAwaiting: Boolean) {
    val granted = canDrawOverlays()
    if (granted) {
      awaitingAuthorization = false
      if (!everGranted) {
        everGranted = true
        scope.launch { settingsRepository.setOverlayEverGranted(true) }
      }
    } else if (clearAwaiting) {
      awaitingAuthorization = false
    }

    val effectiveMode =
      if (!granted && _displayMode.value == VisualizerDisplayMode.OVERLAY) {
        VisualizerDisplayMode.INTERNAL
      } else {
        _displayMode.value
      }

    _permissionStatus.value =
      resolvePermissionStatus(
        hasPermission = granted,
        everGranted = everGranted,
        awaitingAuthorization = awaitingAuthorization,
        displayMode = effectiveMode,
      )
  }

  fun markAwaitingAuthorization() {
    awaitingAuthorization = true
    _permissionStatus.value =
      resolvePermissionStatus(
        hasPermission = canDrawOverlays(),
        everGranted = everGranted,
        awaitingAuthorization = true,
        displayMode = _displayMode.value,
      )
  }

  fun openOverlayPermissionSettings(launchContext: Context) {
    markAwaitingAuthorization()
    val packageUri = Uri.parse("package:${context.packageName}")
    val targetedIntent =
      Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri).apply {
        if (launchContext !is Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
    val started =
      runCatching {
        launchContext.startActivity(targetedIntent)
        true
      }.getOrDefault(false)

    if (!started) {
      val fallbackIntent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
          if (launchContext !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }
      runCatching { launchContext.startActivity(fallbackIntent) }
    }
  }

  fun setDisplayMode(mode: VisualizerDisplayMode): Boolean {
    if (mode == VisualizerDisplayMode.OVERLAY && !canDrawOverlays()) {
      refreshPermissionStatusInternal(clearAwaiting = false)
      syncWindowAttachment()
      return false
    }
    _displayMode.value = mode
    scope.launch { settingsRepository.setVisualizerDisplayMode(mode) }
    refreshPermissionStatusInternal(clearAwaiting = false)
    syncWindowAttachment()
    return true
  }

  fun returnToInternalMode() {
    awaitingAuthorization = false
    _displayMode.value = VisualizerDisplayMode.INTERNAL
    scope.launch { settingsRepository.setVisualizerDisplayMode(VisualizerDisplayMode.INTERNAL) }
    refreshPermissionStatusInternal(clearAwaiting = true)
    syncWindowAttachment()
  }

  fun updateAppForeground(inForeground: Boolean) {
    if (isAppInForeground == inForeground) return
    isAppInForeground = inForeground
    if (inForeground) {
      refreshPermissionStatusInternal(clearAwaiting = true)
    }
    syncWindowAttachment()
  }

  fun updatePlaybackState(playing: Boolean, artworkUri: String?) {
    val artChanged = artworkUri != currentArtworkUri
    isPlaying = playing
    currentArtworkUri = artworkUri
    if (artChanged) {
      visualizerAnalyzer.onTrackChanged()
      refreshPaletteAsync()
    }
    syncWindowAttachment()
  }

  fun onTrackChanged() {
    visualizerAnalyzer.onTrackChanged()
  }

  fun updateTrackProgress(positionMs: Long, durationMs: Long) {
    visualizerAnalyzer.updateTrackProgress(positionMs, durationMs)
  }

  fun setInternalObserving(observing: Boolean) {
    visualizerAnalyzer.setInternalObserving(observing)
  }

  fun setPreviewObserving(observing: Boolean) {
    visualizerAnalyzer.setPreviewObserving(observing)
  }

  fun setDynamicLightObserving(observing: Boolean) {
    visualizerAnalyzer.setDynamicLightObserving(observing)
  }

  /**
   * Records dynamic UI preference without ever disabling, detaching, or resetting visual effects
   * or the system overlay.
   */
  fun setDynamicUiModeEnabled(enabled: Boolean) {
    dynamicUiModeEnabled = enabled
  }

  fun setSelectedEffect(effect: VisualizerEffect) {
    _selectedEffect.value = effect
    val cfg = effectConfigurationRepository.getFor(effect)
    overlayView?.setEffectAndConfig(effect, cfg, snapImmediately = false)
    refreshPaletteAsync()
    scope.launch { settingsRepository.setSelectedVisualizerEffect(effect) }
  }

  fun setVideoColorSyncPalette(palette: EdgeVisualPalette?) {
    currentVideoSyncPalette = palette
    overlayView?.setVideoSyncPalette(palette)
  }

  fun readVisualizerFrame(out: AudioVisualFrameBuffer) {
    visualizerAnalyzer.readInto(out)
  }

  fun readMusicalFeatures(out: MusicalFeatureState) {
    visualizerAnalyzer.readFeaturesInto(out)
  }

  fun onServiceDestroyed() {
    isPlaying = false
    currentArtworkUri = null
    runOnMain { detachOverlayView() }
  }

  private fun refreshPaletteAsync() {
    val view = overlayView
    val activeConfig = effectConfigurationRepository.getFor(_selectedEffect.value)
    val needsCoverPalette =
      musicSyncEnabled || activeConfig.colorMode == com.sonora.musiclocal.domain.model.VisualizerColorMode.MUSICAL_RAINBOW
    if (!needsCoverPalette) {
      view?.setPaletteState(syncEnabled = false, coverPalette = EdgeVisualPalette.NormalEffect)
      return
    }
    val uri = currentArtworkUri
    paletteJob?.cancel()
    paletteJob =
      scope.launch {
        val extracted = CoverPaletteExtractor.extractForUri(context, uri)
        currentCoverPalette = extracted
        overlayView?.setPaletteState(syncEnabled = musicSyncEnabled, coverPalette = extracted)
      }
  }

  private fun syncWindowAttachment() {
    runOnMain {
      val granted = canDrawOverlays()
      val effectiveMode = _displayMode.value

      if (!granted && _displayMode.value == VisualizerDisplayMode.OVERLAY) {
        refreshPermissionStatusInternal(clearAwaiting = false)
      }

      val attach =
        shouldAttachWindow(
          isAppInForeground = isAppInForeground,
          displayMode = effectiveMode,
          isPlaying = isPlaying,
          hasPermission = granted,
          dynamicUiModeEnabled = dynamicUiModeEnabled,
        )

      if (attach) {
        attachOverlayView()
      } else {
        detachOverlayView()
      }
    }
  }

  private fun attachOverlayView() {
    val wm = windowManager ?: return
    val existing = overlayView
    val activeEffect = _selectedEffect.value
    val activeConfig = effectConfigurationRepository.getFor(activeEffect)
    val activeLighting = _musicVisualizationSettings.value
    val activeSession = _hasAudioSession.value
    val activeVideoPalette = currentVideoSyncPalette
    if (existing != null) {
      existing.setEffectAndConfig(activeEffect, activeConfig, snapImmediately = false)
      existing.setLightingSettings(activeLighting)
      existing.setHasAudioSession(activeSession)
      existing.setPaletteState(syncEnabled = musicSyncEnabled, coverPalette = currentCoverPalette)
      existing.setVideoSyncPalette(activeVideoPalette)
      existing.startAnimating()
      visualizerAnalyzer.setOverlayObserving(true)
      _isOverlayWindowAttached.value = true
      startPermissionWatcher()
      return
    }

    val newView =
      EdgeOverlayView(
        context = context,
        onReadFeatures = visualizerAnalyzer::readFeaturesInto,
      ).apply {
        setEffectAndConfig(activeEffect, activeConfig, snapImmediately = true)
        setLightingSettings(activeLighting)
        setHasAudioSession(activeSession)
        setPaletteState(
          syncEnabled = musicSyncEnabled,
          coverPalette = currentCoverPalette,
          snapImmediately = true,
        )
        setVideoSyncPalette(activeVideoPalette, snapImmediately = true)
      }

    val params = createOverlayLayoutParams()
    val added =
      runCatching {
        wm.addView(newView, params)
        true
      }.getOrElse { error ->
        if (error is WindowManager.BadTokenException || error is SecurityException) {
          refreshPermissionStatusInternal(clearAwaiting = false)
        }
        false
      }

    if (added) {
      overlayView = newView
      visualizerAnalyzer.setOverlayObserving(true)
      newView.startAnimating()
      _isOverlayWindowAttached.value = true
      startPermissionWatcher()
    } else {
      newView.stopAnimating()
      visualizerAnalyzer.setOverlayObserving(false)
      _isOverlayWindowAttached.value = false
      stopPermissionWatcher()
    }
  }

  private fun detachOverlayView() {
    stopPermissionWatcher()
    visualizerAnalyzer.setOverlayObserving(false)
    val view = overlayView ?: run {
      _isOverlayWindowAttached.value = false
      return
    }
    overlayView = null
    view.stopAnimating()
    runCatching { windowManager?.removeViewImmediate(view) }
    _isOverlayWindowAttached.value = false
  }

  private fun startPermissionWatcher() {
    if (permissionWatchJob?.isActive == true) return
    permissionWatchJob =
      scope.launch {
        while (isActive && _isOverlayWindowAttached.value) {
          delay(PERMISSION_WATCH_INTERVAL_MS)
          if (!canDrawOverlays()) {
            refreshPermissionStatusInternal(clearAwaiting = false)
            detachOverlayView()
            break
          }
        }
      }
  }

  private fun stopPermissionWatcher() {
    permissionWatchJob?.cancel()
    permissionWatchJob = null
  }

  private fun createOverlayLayoutParams(): WindowManager.LayoutParams {
    val flags =
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

    return WindowManager.LayoutParams(
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      flags,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      }
    }
  }

  private fun runOnMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      block()
    } else {
      mainHandler.post(block)
    }
  }
}
