package com.sonora.musiclocal.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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
}
