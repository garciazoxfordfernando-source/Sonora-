package com.sonora.musiclocal.data.repository

import com.sonora.musiclocal.data.local.preferences.PreferencesDataStore
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.VisualizerColorMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single source of truth for per-effect musical feature configurations.
 * Shared across the Effects tab, live previews, in-app edge visualizer, and system overlay.
 */
@Singleton
class EffectConfigurationRepository @Inject constructor(
  private val prefs: PreferencesDataStore,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val defaultMap: Map<VisualizerEffect, EffectConfiguration> =
    VisualizerEffect.entries.associateWith { EffectConfiguration.defaultFor(it) }

  private val _configurations = MutableStateFlow(defaultMap)
  val configurations: StateFlow<Map<VisualizerEffect, EffectConfiguration>> =
    _configurations.asStateFlow()

  init {
    scope.launch {
      prefs.effectConfigurationsFlow.collect { loaded ->
        _configurations.value = loaded
      }
    }
  }

  fun getFor(effect: VisualizerEffect): EffectConfiguration =
    _configurations.value[effect] ?: EffectConfiguration.defaultFor(effect)

  fun updateConfiguration(config: EffectConfiguration) {
    _configurations.update { current ->
      current + (config.effect to config)
    }
    scope.launch {
      prefs.setEffectConfiguration(config)
    }
  }

  fun toggleFeature(effect: VisualizerEffect, feature: MusicalFeature) {
    val current = getFor(effect)
    val nextSet =
      if (feature in current.enabledFeatures) current.enabledFeatures - feature
      else current.enabledFeatures + feature
    updateConfiguration(current.copy(enabledFeatures = nextSet))
  }

  fun applyFeatures(effect: VisualizerEffect, features: Set<MusicalFeature>) {
    val current = getFor(effect)
    updateConfiguration(current.copy(enabledFeatures = features))
  }

  fun updateTuning(
    effect: VisualizerEffect,
    intensity: Float? = null,
    glowLevel: Float? = null,
    speedMultiplier: Float? = null,
    verticalAnimationIntensity: Float? = null,
  ) {
    val current = getFor(effect)
    updateConfiguration(
      current.copy(
        intensity = (intensity ?: current.intensity).coerceIn(
          EffectConfiguration.MIN_INTENSITY,
          EffectConfiguration.MAX_INTENSITY,
        ),
        glowLevel = (glowLevel ?: current.glowLevel).coerceIn(
          EffectConfiguration.MIN_GLOW_LEVEL,
          EffectConfiguration.MAX_GLOW_LEVEL,
        ),
        speedMultiplier = (speedMultiplier ?: current.speedMultiplier).coerceIn(
          EffectConfiguration.MIN_SPEED_MULTIPLIER,
          EffectConfiguration.MAX_SPEED_MULTIPLIER,
        ),
        verticalAnimationIntensity = (verticalAnimationIntensity ?: current.verticalAnimationIntensity)
          .let { if (it.isFinite()) it else EffectConfiguration.DEFAULT_VERTICAL_ANIMATION_INTENSITY }
          .coerceIn(
            EffectConfiguration.MIN_VERTICAL_ANIMATION_INTENSITY,
            EffectConfiguration.MAX_VERTICAL_ANIMATION_INTENSITY,
          ),
      )
    )
  }

  fun updateColorMode(effect: VisualizerEffect, colorMode: VisualizerColorMode) {
    val current = getFor(effect)
    if (current.colorMode == colorMode) return
    updateConfiguration(current.copy(colorMode = colorMode))
  }

  fun updateEqualizer3DAnimationMode(
    effect: VisualizerEffect,
    mode: Equalizer3DAnimationMode,
  ) {
    val current = getFor(effect)
    if (current.equalizer3DAnimationMode == mode) return
    updateConfiguration(current.copy(equalizer3DAnimationMode = mode))
  }

  fun resetEffect(effect: VisualizerEffect) {
    val defaults = EffectConfiguration.defaultFor(effect)
    _configurations.update { current ->
      current + (effect to defaults)
    }
    scope.launch {
      prefs.resetEffectConfiguration(effect)
    }
  }
}
