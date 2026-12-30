package com.sonora.musiclocal.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sonoraDataStore: DataStore<Preferences> by preferencesDataStore(name = "sonora_settings")

data class AudioEnhancementSettings(
  val normalizationEnabled: Boolean = false,
  val gaplessEnabled: Boolean = true,
  val crossfadeMs: Int = 0,
  val silenceTrimEnabled: Boolean = false,
  val playbackSpeed: Float = 1.0f,
) {
  fun clamped(): AudioEnhancementSettings =
    copy(
      crossfadeMs = crossfadeMs.coerceIn(0, 10_000),
      playbackSpeed = playbackSpeed.coerceIn(0.5f, 2.0f),
    )
}

data class MediaContinuityState(
  val lastSongId: Long? = null,
  val lastSongUri: String = "",
  val lastPositionMs: Long = 0L,
  val lastDurationMs: Long = 0L,
  val lastQueueIdsCsv: String = "",
  val updatedAtMs: Long = 0L,
) {
  val hasResumableTrack: Boolean
    get() = lastSongId != null && lastSongUri.isNotBlank() && lastPositionMs > 0L

  fun queueIds(): List<Long> =
    if (lastQueueIdsCsv.isBlank()) emptyList()
    else lastQueueIdsCsv.split(',').mapNotNull { it.trim().toLongOrNull() }
}

@Singleton
class PreferencesDataStore @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val HIDE_UNKNOWN_ARTIST = booleanPreferencesKey("hide_unknown_artist")
    val MUSIC_SYNC_ENABLED = booleanPreferencesKey("music_sync_enabled")
    val VISUALIZER_DISPLAY_MODE = stringPreferencesKey("visualizer_display_mode")
    val OVERLAY_EVER_GRANTED = booleanPreferencesKey("overlay_ever_granted")
    val SELECTED_VISUALIZER_EFFECT = stringPreferencesKey("selected_visualizer_effect")
    val DYNAMIC_UI_ENABLED = booleanPreferencesKey("dynamic_ui_enabled")
    val LAST_DYNAMIC_SEED_ARGB = intPreferencesKey("last_dynamic_seed_argb")
    val LAST_DYNAMIC_SONG_KEY = stringPreferencesKey("last_dynamic_song_key")

    // MUSIC VISUALIZATION settings
    val MV_MUSIC_VIDEOS_ENABLED = booleanPreferencesKey("mv_music_videos_enabled")
    val MV_MUSIC_RECOGNITION_ENABLED = booleanPreferencesKey("mv_music_recognition_enabled")
    val MV_COMPATIBLE_VIDEO_PLAYBACK = booleanPreferencesKey("mv_compatible_video_playback")
    val MV_MANUAL_CLASSIFICATION_CONFIRM = booleanPreferencesKey("mv_manual_classification_confirm")
    val MV_REACTIVE_LIGHTING_ENABLED = booleanPreferencesKey("mv_reactive_lighting_enabled")
    val MV_BASS_RESPONSE_ENABLED = booleanPreferencesKey("mv_bass_response_enabled")
    val MV_MID_RESPONSE_ENABLED = booleanPreferencesKey("mv_mid_response_enabled")
    val MV_HIGH_RESPONSE_ENABLED = booleanPreferencesKey("mv_high_response_enabled")
    val MV_LIGHTING_INTENSITY = floatPreferencesKey("mv_lighting_intensity")
    val MV_LIGHTING_SMOOTHING = floatPreferencesKey("mv_lighting_smoothing")
    val MV_VIDEO_COLOR_SYNC_ENABLED = booleanPreferencesKey("mv_video_color_sync_enabled")
    val MV_COLOR_UPDATE_SPEED = floatPreferencesKey("mv_color_update_speed")
    val MV_COLOR_TRANSITION_SMOOTHNESS = floatPreferencesKey("mv_color_transition_smoothness")
    val MV_COLOR_ADAPTATION_INTENSITY = floatPreferencesKey("mv_color_adaptation_intensity")
    val MV_BACKGROUND_GLOW_ENABLED = booleanPreferencesKey("mv_background_glow_enabled")
    val MV_BORDER_LIGHTING_ENABLED = booleanPreferencesKey("mv_border_lighting_enabled")
    val MV_PARTICLES_ENABLED = booleanPreferencesKey("mv_particles_enabled")
    val MV_REFLECTIONS_ENABLED = booleanPreferencesKey("mv_reflections_enabled")
    val MV_DECORATIVE_ELEMENTS_ENABLED = booleanPreferencesKey("mv_decorative_elements_enabled")

    // Audio Enhancement settings (non-destructive)
    val ENH_NORM_ENABLED = booleanPreferencesKey("enh_norm_enabled")
    val ENH_GAPLESS_ENABLED = booleanPreferencesKey("enh_gapless_enabled")
    val ENH_CROSSFADE_MS = intPreferencesKey("enh_crossfade_ms")
    val ENH_SILENCE_TRIM_ENABLED = booleanPreferencesKey("enh_silence_trim_enabled")
    val ENH_PLAYBACK_SPEED = floatPreferencesKey("enh_playback_speed")

    // Media Continuity state
    val LAST_SONG_ID = longPreferencesKey("last_song_id")
    val LAST_SONG_URI = stringPreferencesKey("last_song_uri")
    val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
    val LAST_DURATION_MS = longPreferencesKey("last_duration_ms")
    val LAST_QUEUE_IDS_CSV = stringPreferencesKey("last_queue_ids_csv")
    val LAST_CONTINUITY_UPDATED_MS = longPreferencesKey("last_continuity_updated_ms")

    fun effectConfigKey(effect: VisualizerEffect) =
      stringPreferencesKey("effect_config_${effect.name.lowercase()}")
  }

  val themeModeFlow: Flow<ThemeMode> =
    context.sonoraDataStore.data.map { prefs ->
      val raw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
      runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

  val hideUnknownArtistFlow: Flow<Boolean> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.HIDE_UNKNOWN_ARTIST] ?: true
    }

  val musicSyncEnabledFlow: Flow<Boolean> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.MUSIC_SYNC_ENABLED] ?: false
    }

  val visualizerDisplayModeFlow: Flow<VisualizerDisplayMode> =
    context.sonoraDataStore.data.map { prefs ->
      val raw = prefs[Keys.VISUALIZER_DISPLAY_MODE] ?: VisualizerDisplayMode.INTERNAL.name
      runCatching { VisualizerDisplayMode.valueOf(raw) }
        .getOrDefault(VisualizerDisplayMode.INTERNAL)
    }

  val overlayEverGrantedFlow: Flow<Boolean> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.OVERLAY_EVER_GRANTED] ?: false
    }

  val selectedVisualizerEffectFlow: Flow<VisualizerEffect> =
    context.sonoraDataStore.data.map { prefs ->
      VisualizerEffect.fromStorageKey(prefs[Keys.SELECTED_VISUALIZER_EFFECT])
    }

  val effectConfigurationsFlow: Flow<Map<VisualizerEffect, EffectConfiguration>> =
    context.sonoraDataStore.data.map { prefs ->
      VisualizerEffect.entries.associateWith { effect ->
        val raw = prefs[Keys.effectConfigKey(effect)]
        EffectConfiguration.deserialize(effect, raw)
      }
    }

  val dynamicUiEnabledFlow: Flow<Boolean> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.DYNAMIC_UI_ENABLED] ?: false
    }

  val lastDynamicThemeSeedArgbFlow: Flow<Int?> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.LAST_DYNAMIC_SEED_ARGB]
    }

  val lastDynamicThemeSongKeyFlow: Flow<String?> =
    context.sonoraDataStore.data.map { prefs ->
      prefs[Keys.LAST_DYNAMIC_SONG_KEY]
    }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.sonoraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setHideUnknownArtist(hide: Boolean) {
    context.sonoraDataStore.edit { it[Keys.HIDE_UNKNOWN_ARTIST] = hide }
  }

  suspend fun setMusicSyncEnabled(enabled: Boolean) {
    context.sonoraDataStore.edit { it[Keys.MUSIC_SYNC_ENABLED] = enabled }
  }

  suspend fun setVisualizerDisplayMode(mode: VisualizerDisplayMode) {
    context.sonoraDataStore.edit { it[Keys.VISUALIZER_DISPLAY_MODE] = mode.name }
  }

  suspend fun setOverlayEverGranted(granted: Boolean) {
    context.sonoraDataStore.edit { it[Keys.OVERLAY_EVER_GRANTED] = granted }
  }

  suspend fun setSelectedVisualizerEffect(effect: VisualizerEffect) {
    context.sonoraDataStore.edit { it[Keys.SELECTED_VISUALIZER_EFFECT] = effect.name }
  }

  suspend fun setEffectConfiguration(config: EffectConfiguration) {
    context.sonoraDataStore.edit { prefs ->
      prefs[Keys.effectConfigKey(config.effect)] = config.serialize()
    }
  }

  suspend fun resetEffectConfiguration(effect: VisualizerEffect) {
    context.sonoraDataStore.edit { prefs ->
      prefs.remove(Keys.effectConfigKey(effect))
    }
  }

  suspend fun setDynamicUiEnabled(enabled: Boolean) {
    context.sonoraDataStore.edit { it[Keys.DYNAMIC_UI_ENABLED] = enabled }
  }

  val musicVisualizationSettingsFlow: Flow<MusicVisualizationSettings> =
    context.sonoraDataStore.data.map { prefs ->
      MusicVisualizationSettings(
        musicVideosEnabled = prefs[Keys.MV_MUSIC_VIDEOS_ENABLED] ?: true,
        musicRecognitionEnabled = prefs[Keys.MV_MUSIC_RECOGNITION_ENABLED] ?: true,
        allowCompatibleVideoPlayback = prefs[Keys.MV_COMPATIBLE_VIDEO_PLAYBACK] ?: true,
        manualClassificationConfirmEnabled = prefs[Keys.MV_MANUAL_CLASSIFICATION_CONFIRM] ?: true,
        reactiveLightingEnabled = prefs[Keys.MV_REACTIVE_LIGHTING_ENABLED] ?: true,
        bassResponseEnabled = prefs[Keys.MV_BASS_RESPONSE_ENABLED] ?: true,
        midResponseEnabled = prefs[Keys.MV_MID_RESPONSE_ENABLED] ?: true,
        highResponseEnabled = prefs[Keys.MV_HIGH_RESPONSE_ENABLED] ?: true,
        lightingIntensity =
          prefs[Keys.MV_LIGHTING_INTENSITY] ?: MusicVisualizationSettings.DEFAULT_LIGHTING_INTENSITY,
        lightingSmoothing =
          prefs[Keys.MV_LIGHTING_SMOOTHING] ?: MusicVisualizationSettings.DEFAULT_LIGHTING_SMOOTHING,
        videoColorSyncEnabled = prefs[Keys.MV_VIDEO_COLOR_SYNC_ENABLED] ?: false,
        colorUpdateSpeed =
          prefs[Keys.MV_COLOR_UPDATE_SPEED] ?: MusicVisualizationSettings.DEFAULT_COLOR_UPDATE_SPEED,
        colorTransitionSmoothness =
          prefs[Keys.MV_COLOR_TRANSITION_SMOOTHNESS]
            ?: MusicVisualizationSettings.DEFAULT_COLOR_TRANSITION_SMOOTHNESS,
        colorAdaptationIntensity =
          prefs[Keys.MV_COLOR_ADAPTATION_INTENSITY]
            ?: MusicVisualizationSettings.DEFAULT_COLOR_ADAPTATION_INTENSITY,
        backgroundGlowEnabled = prefs[Keys.MV_BACKGROUND_GLOW_ENABLED] ?: true,
        borderLightingEnabled = prefs[Keys.MV_BORDER_LIGHTING_ENABLED] ?: true,
        particlesEnabled = prefs[Keys.MV_PARTICLES_ENABLED] ?: false,
        reflectionsEnabled = prefs[Keys.MV_REFLECTIONS_ENABLED] ?: true,
        decorativeElementsEnabled = prefs[Keys.MV_DECORATIVE_ELEMENTS_ENABLED] ?: true,
      ).clamped()
    }

  suspend fun setMusicVisualizationSettings(settings: MusicVisualizationSettings) {
    val s = settings.clamped()
    context.sonoraDataStore.edit { prefs ->
      prefs[Keys.MV_MUSIC_VIDEOS_ENABLED] = s.musicVideosEnabled
      prefs[Keys.MV_MUSIC_RECOGNITION_ENABLED] = s.musicRecognitionEnabled
      prefs[Keys.MV_COMPATIBLE_VIDEO_PLAYBACK] = s.allowCompatibleVideoPlayback
      prefs[Keys.MV_MANUAL_CLASSIFICATION_CONFIRM] = s.manualClassificationConfirmEnabled
      prefs[Keys.MV_REACTIVE_LIGHTING_ENABLED] = s.reactiveLightingEnabled
      prefs[Keys.MV_BASS_RESPONSE_ENABLED] = s.bassResponseEnabled
      prefs[Keys.MV_MID_RESPONSE_ENABLED] = s.midResponseEnabled
      prefs[Keys.MV_HIGH_RESPONSE_ENABLED] = s.highResponseEnabled
      prefs[Keys.MV_LIGHTING_INTENSITY] = s.lightingIntensity
      prefs[Keys.MV_LIGHTING_SMOOTHING] = s.lightingSmoothing
      prefs[Keys.MV_VIDEO_COLOR_SYNC_ENABLED] = s.videoColorSyncEnabled
      prefs[Keys.MV_COLOR_UPDATE_SPEED] = s.colorUpdateSpeed
      prefs[Keys.MV_COLOR_TRANSITION_SMOOTHNESS] = s.colorTransitionSmoothness
      prefs[Keys.MV_COLOR_ADAPTATION_INTENSITY] = s.colorAdaptationIntensity
      prefs[Keys.MV_BACKGROUND_GLOW_ENABLED] = s.backgroundGlowEnabled
      prefs[Keys.MV_BORDER_LIGHTING_ENABLED] = s.borderLightingEnabled
      prefs[Keys.MV_PARTICLES_ENABLED] = s.particlesEnabled
      prefs[Keys.MV_REFLECTIONS_ENABLED] = s.reflectionsEnabled
      prefs[Keys.MV_DECORATIVE_ELEMENTS_ENABLED] = s.decorativeElementsEnabled
    }
  }

  suspend fun setLastDynamicThemeAppearance(songKey: String, seedArgb: Int) {
    context.sonoraDataStore.edit { prefs ->
      prefs[Keys.LAST_DYNAMIC_SONG_KEY] = songKey
      prefs[Keys.LAST_DYNAMIC_SEED_ARGB] = seedArgb
    }
  }

  val audioEnhancementSettingsFlow: Flow<AudioEnhancementSettings> =
    context.sonoraDataStore.data.map { prefs ->
      AudioEnhancementSettings(
        normalizationEnabled = prefs[Keys.ENH_NORM_ENABLED] ?: false,
        gaplessEnabled = prefs[Keys.ENH_GAPLESS_ENABLED] ?: true,
        crossfadeMs = prefs[Keys.ENH_CROSSFADE_MS] ?: 0,
        silenceTrimEnabled = prefs[Keys.ENH_SILENCE_TRIM_ENABLED] ?: false,
        playbackSpeed = prefs[Keys.ENH_PLAYBACK_SPEED] ?: 1.0f,
      ).clamped()
    }

  suspend fun setAudioEnhancementSettings(settings: AudioEnhancementSettings) {
    val s = settings.clamped()
    context.sonoraDataStore.edit { prefs ->
      prefs[Keys.ENH_NORM_ENABLED] = s.normalizationEnabled
      prefs[Keys.ENH_GAPLESS_ENABLED] = s.gaplessEnabled
      prefs[Keys.ENH_CROSSFADE_MS] = s.crossfadeMs
      prefs[Keys.ENH_SILENCE_TRIM_ENABLED] = s.silenceTrimEnabled
      prefs[Keys.ENH_PLAYBACK_SPEED] = s.playbackSpeed
    }
  }

  val mediaContinuityFlow: Flow<MediaContinuityState> =
    context.sonoraDataStore.data.map { prefs ->
      MediaContinuityState(
        lastSongId = prefs[Keys.LAST_SONG_ID],
        lastSongUri = prefs[Keys.LAST_SONG_URI].orEmpty(),
        lastPositionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L),
        lastDurationMs = (prefs[Keys.LAST_DURATION_MS] ?: 0L).coerceAtLeast(0L),
        lastQueueIdsCsv = prefs[Keys.LAST_QUEUE_IDS_CSV].orEmpty(),
        updatedAtMs = prefs[Keys.LAST_CONTINUITY_UPDATED_MS] ?: 0L,
      )
    }

  suspend fun saveMediaContinuity(state: MediaContinuityState) {
    context.sonoraDataStore.edit { prefs ->
      val songId = state.lastSongId
      if (songId != null) {
        prefs[Keys.LAST_SONG_ID] = songId
      } else {
        prefs.remove(Keys.LAST_SONG_ID)
      }
      prefs[Keys.LAST_SONG_URI] = state.lastSongUri
      prefs[Keys.LAST_POSITION_MS] = state.lastPositionMs.coerceAtLeast(0L)
      prefs[Keys.LAST_DURATION_MS] = state.lastDurationMs.coerceAtLeast(0L)
      prefs[Keys.LAST_QUEUE_IDS_CSV] = state.lastQueueIdsCsv
      prefs[Keys.LAST_CONTINUITY_UPDATED_MS] =
        if (state.updatedAtMs > 0L) state.updatedAtMs else System.currentTimeMillis()
    }
  }

  suspend fun clearMediaContinuity() {
    context.sonoraDataStore.edit { prefs ->
      prefs.remove(Keys.LAST_SONG_ID)
      prefs.remove(Keys.LAST_SONG_URI)
      prefs.remove(Keys.LAST_POSITION_MS)
      prefs.remove(Keys.LAST_DURATION_MS)
      prefs.remove(Keys.LAST_QUEUE_IDS_CSV)
      prefs.remove(Keys.LAST_CONTINUITY_UPDATED_MS)
    }
  }
}
