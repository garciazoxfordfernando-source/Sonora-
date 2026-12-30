package com.sonora.musiclocal.domain.model

import kotlin.math.pow

enum class RepeatMode {
  OFF,
  ONE,
  ALL;

  fun next(): RepeatMode =
    when (this) {
      OFF -> ALL
      ALL -> ONE
      ONE -> OFF
    }
}

enum class ThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

enum class VisualizerDisplayMode {
  INTERNAL,
  OVERLAY,
}

enum class OverlayPermissionStatus {
  NOT_GRANTED,
  AWAITING_AUTHORIZATION,
  GRANTED,
  REVOKED,
  ACTIVE,
}

/**
 * All 12 real Sonora visual effects:
 * - 10 original effects (Equalizer, Waveform, Spectrum Circle, Mirror, Frequency Line,
 *   Pulse Rings, Radial Spectrum, Audio Dots, Flow Wave, 3D Equalizer).
 * - 2 new effects (Neon Grid, Aurora Flow).
 */
enum class VisualizerEffect(
  val displayName: String,
  val subtitle: String,
  val indexNumber: Int,
  val isNewEffect: Boolean = false,
) {
  EQUALIZER("Equalizer", "Barras neón armónicas", 1),
  WAVEFORM("Waveform", "Onda fluida multicapa", 2),
  SPECTRUM_CIRCLE("Spectrum Circle", "Arcos espectrales en esquinas", 3),
  MIRROR("Mirror", "Reflejo dual de espectro", 4),
  FREQUENCY_LINE("Frequency Line", "Línea ondulante con estela", 5),
  PULSE_RINGS("Pulse Rings", "Anillos de pulso reactivos", 6),
  RADIAL_SPECTRUM("Radial Spectrum", "Rayos luminosos angulares", 7),
  AUDIO_DOTS("Audio Dots", "Matriz de nodos luminosos", 8),
  FLOW_WAVE("Flow Wave", "Velos armónicos en capas", 9),
  EQUALIZER_3D("3D Equalizer", "Columnas en perspectiva 3D", 10),
  NEON_GRID("Neon Grid", "Geometría luminosa dinámica", 11, isNewEffect = true),
  AURORA_FLOW("Aurora Flow", "Formas de luz fluidas", 12, isNewEffect = true);

  companion object {
    fun fromStorageKey(raw: String?): VisualizerEffect {
      if (raw.isNullOrBlank()) return EQUALIZER
      return runCatching { valueOf(raw) }.getOrDefault(EQUALIZER)
    }
  }
}

/**
 * User-selectable musical features that can independently drive any Sonora visual effect.
 * No feature is mandatory on any effect.
 */
enum class MusicalFeature(
  val label: String,
  val shortLabel: String,
  val description: String,
) {
  VOCALS("Voces", "Voces", "Actividad vocal estimada (separada de medios planos)"),
  IMPACTS("Golpes musicales", "Golpes", "Impactos, bombos y transientes de percusión"),
  BASS("Graves", "Graves", "Energía en frecuencias subgraves y graves"),
  MID("Frecuencias medias", "Medios", "Cuerpo instrumental en rango medio"),
  HIGH("Agudos", "Agudos", "Brillo, platillos y armónicos superiores"),
  RHYTHM("Ritmo", "Ritmo", "Pulso rítmico continuo y cadencia"),
  TEMPO("Tempo", "Tempo", "Velocidad estimada del pulso (BPM)"),
  MELODY("Melodía", "Melodía", "Evolución tonal y movimiento armónico"),
  ENERGY("Energía musical", "Energía", "Intensidad global dinámica de la sección"),
  TRANSITIONS("Transiciones", "Trans.", "Cambios de sección, subidas y cierres");

  companion object {
    val ALL: Set<MusicalFeature> = entries.toSet()
    val NONE: Set<MusicalFeature> = emptySet()
  }
}

enum class SongPhase {
  SILENCE,
  INTRO,
  ACTIVE,
  ENDING_FADE,
}

enum class EffectFeaturePreset(
  val label: String,
  val features: Set<MusicalFeature>,
) {
  ALL("Todas las características", MusicalFeature.ALL),
  VOCALS_ONLY("Solo voces", setOf(MusicalFeature.VOCALS)),
  IMPACTS_ONLY("Solo golpes", setOf(MusicalFeature.IMPACTS)),
  BASS_ONLY("Solo graves", setOf(MusicalFeature.BASS)),
  MID_ONLY("Solo medios", setOf(MusicalFeature.MID)),
  HIGH_ONLY("Solo agudos", setOf(MusicalFeature.HIGH)),
  RHYTHM_ONLY("Solo ritmo", setOf(MusicalFeature.RHYTHM, MusicalFeature.TEMPO)),
  MELODY_ONLY("Solo melodía", setOf(MusicalFeature.MELODY)),
  VOCALS_AND_RHYTHM(
    "Voces y ritmo",
    setOf(MusicalFeature.VOCALS, MusicalFeature.RHYTHM, MusicalFeature.TEMPO),
  ),
  VOCALS_AND_BASS("Voces y graves", setOf(MusicalFeature.VOCALS, MusicalFeature.BASS)),
  BASS_MID_HIGH(
    "Graves, medios y agudos",
    setOf(MusicalFeature.BASS, MusicalFeature.MID, MusicalFeature.HIGH),
  ),
  CUSTOM("Combinación personalizada", emptySet());

  companion object {
    fun detectFromFeatures(features: Set<MusicalFeature>): EffectFeaturePreset {
      return entries.firstOrNull { it != CUSTOM && it.features == features } ?: CUSTOM
    }
  }
}

/**
 * Shared chromatic mode applicable to all existing visualizers without creating duplicate effects
 * or altering geometry/animation behavior.
 */
enum class VisualizerColorMode(
  val label: String,
  val subtitle: String,
) {
  ORIGINAL("Colores originales", "Paleta clásica del efecto o sincronizada"),
  MUSICAL_RAINBOW("Arcoíris Musical", "Colores reales de la portada o vídeo sincronizados al ritmo");

  companion object {
    fun fromStorageKey(raw: String?): VisualizerColorMode {
      if (raw.isNullOrBlank()) return ORIGINAL
      return runCatching { valueOf(raw.trim()) }.getOrDefault(ORIGINAL)
    }
  }
}

/**
 * Independent animation modes for the existing 3D Equalizer visualizer.
 */
enum class Equalizer3DAnimationMode(
  val label: String,
  val subtitle: String,
) {
  NORMAL("Normal", "Los pilares reaccionan directamente al audio"),
  OCEAN_WAVE("Ola de mar", "Ondas continuas propagadas entre pilares");

  companion object {
    fun fromStorageKey(raw: String?): Equalizer3DAnimationMode {
      if (raw.isNullOrBlank()) return NORMAL
      return runCatching { valueOf(raw.trim()) }.getOrDefault(NORMAL)
    }
  }
}

/**
 * Per-effect persistent configuration controlling which musical features influence the effect,
 * its independent chromatic mode, 3D Equalizer animation mode, and visual tuning parameters.
 */
data class EffectConfiguration(
  val effect: VisualizerEffect,
  val enabledFeatures: Set<MusicalFeature> = MusicalFeature.ALL,
  val intensity: Float = DEFAULT_INTENSITY,
  val glowLevel: Float = DEFAULT_GLOW_LEVEL,
  val speedMultiplier: Float = DEFAULT_SPEED_MULTIPLIER,
  val verticalAnimationIntensity: Float = DEFAULT_VERTICAL_ANIMATION_INTENSITY,
  val colorMode: VisualizerColorMode = VisualizerColorMode.ORIGINAL,
  val equalizer3DAnimationMode: Equalizer3DAnimationMode = Equalizer3DAnimationMode.NORMAL,
) {
  val preset: EffectFeaturePreset
    get() = EffectFeaturePreset.detectFromFeatures(enabledFeatures)

  val isDefault: Boolean
    get() =
      enabledFeatures == MusicalFeature.ALL &&
        kotlin.math.abs(intensity - DEFAULT_INTENSITY) < 0.01f &&
        kotlin.math.abs(glowLevel - DEFAULT_GLOW_LEVEL) < 0.01f &&
        kotlin.math.abs(speedMultiplier - DEFAULT_SPEED_MULTIPLIER) < 0.01f &&
        kotlin.math.abs(verticalAnimationIntensity - DEFAULT_VERTICAL_ANIMATION_INTENSITY) < 0.01f &&
        colorMode == VisualizerColorMode.ORIGINAL &&
        equalizer3DAnimationMode == Equalizer3DAnimationMode.NORMAL

  fun isEnabled(feature: MusicalFeature): Boolean = feature in enabledFeatures

  fun activeFeatureCount(): Int = enabledFeatures.size

  fun summaryLabel(): String =
    when {
      enabledFeatures.isEmpty() -> "Sin reacción musical"
      enabledFeatures.size == MusicalFeature.entries.size -> "Todas las características"
      preset != EffectFeaturePreset.CUSTOM -> preset.label
      else -> enabledFeatures.joinToString(", ") { it.shortLabel }
    }

  fun serialize(): String {
    val featuresCsv = enabledFeatures.joinToString(",") { it.name }
    return "v3|$featuresCsv|${"%.2f".format(java.util.Locale.US, intensity)}|" +
      "${"%.2f".format(java.util.Locale.US, glowLevel)}|" +
      "${"%.2f".format(java.util.Locale.US, speedMultiplier)}|" +
      "${"%.2f".format(java.util.Locale.US, verticalAnimationIntensity)}|" +
      "${colorMode.name}|${equalizer3DAnimationMode.name}"
  }

  companion object {
    const val DEFAULT_INTENSITY = 1.0f
    const val MIN_INTENSITY = 0.4f
    const val MAX_INTENSITY = 1.6f

    const val DEFAULT_GLOW_LEVEL = 0.72f
    const val MIN_GLOW_LEVEL = 0.15f
    const val MAX_GLOW_LEVEL = 1.0f

    const val DEFAULT_SPEED_MULTIPLIER = 1.0f
    const val MIN_SPEED_MULTIPLIER = 0.5f
    const val MAX_SPEED_MULTIPLIER = 1.7f

    const val DEFAULT_VERTICAL_ANIMATION_INTENSITY = 1.0f
    const val MIN_VERTICAL_ANIMATION_INTENSITY = 0.0f
    const val MAX_VERTICAL_ANIMATION_INTENSITY = 1.0f

    fun defaultFor(effect: VisualizerEffect): EffectConfiguration =
      EffectConfiguration(
        effect = effect,
        enabledFeatures = MusicalFeature.ALL,
        intensity = DEFAULT_INTENSITY,
        glowLevel = DEFAULT_GLOW_LEVEL,
        speedMultiplier = DEFAULT_SPEED_MULTIPLIER,
        verticalAnimationIntensity = DEFAULT_VERTICAL_ANIMATION_INTENSITY,
        colorMode = VisualizerColorMode.ORIGINAL,
        equalizer3DAnimationMode = Equalizer3DAnimationMode.NORMAL,
      )

    fun deserialize(effect: VisualizerEffect, raw: String?): EffectConfiguration {
      if (raw.isNullOrBlank()) return defaultFor(effect)
      return runCatching {
        val parts = raw.split("|")
        val version = parts[0]
        if (parts.size < 5 || (version != "v1" && version != "v2" && version != "v3")) {
          return@runCatching defaultFor(effect)
        }
        val features =
          if (parts[1].isBlank()) {
            emptySet()
          } else {
            parts[1]
              .split(",")
              .mapNotNull { token -> runCatching { MusicalFeature.valueOf(token.trim()) }.getOrNull() }
              .toSet()
          }
        val intensity = parts[2].toFloatOrNull()?.coerceIn(MIN_INTENSITY, MAX_INTENSITY) ?: DEFAULT_INTENSITY
        val glow = parts[3].toFloatOrNull()?.coerceIn(MIN_GLOW_LEVEL, MAX_GLOW_LEVEL) ?: DEFAULT_GLOW_LEVEL
        val speed = parts[4].toFloatOrNull()?.coerceIn(MIN_SPEED_MULTIPLIER, MAX_SPEED_MULTIPLIER) ?: DEFAULT_SPEED_MULTIPLIER
        val vertical =
          if ((version == "v2" || version == "v3") && parts.size >= 6) {
            parts[5].toFloatOrNull()?.takeIf { it.isFinite() }
              ?.coerceIn(MIN_VERTICAL_ANIMATION_INTENSITY, MAX_VERTICAL_ANIMATION_INTENSITY)
              ?: DEFAULT_VERTICAL_ANIMATION_INTENSITY
          } else {
            DEFAULT_VERTICAL_ANIMATION_INTENSITY
          }
        val colorMode =
          if (version == "v3" && parts.size >= 7) {
            VisualizerColorMode.fromStorageKey(parts[6])
          } else {
            VisualizerColorMode.ORIGINAL
          }
        val eq3dMode =
          if (version == "v3" && parts.size >= 8) {
            Equalizer3DAnimationMode.fromStorageKey(parts[7])
          } else {
            Equalizer3DAnimationMode.NORMAL
          }
        EffectConfiguration(
          effect = effect,
          enabledFeatures = features,
          intensity = intensity,
          glowLevel = glow,
          speedMultiplier = speed,
          verticalAnimationIntensity = vertical,
          colorMode = colorMode,
          equalizer3DAnimationMode = eq3dMode,
        )
      }.getOrDefault(defaultFor(effect))
    }
  }
}

enum class LibraryTab(val labelResId: Int) {
  SONGS(com.sonora.musiclocal.R.string.tab_songs),
  ALBUMS(com.sonora.musiclocal.R.string.tab_albums),
  ARTISTS(com.sonora.musiclocal.R.string.tab_artists),
  FOLDERS(com.sonora.musiclocal.R.string.tab_folders),
  PLAYLISTS(com.sonora.musiclocal.R.string.tab_playlists),
  EFFECTS(com.sonora.musiclocal.R.string.tab_effects),
  VIDEOS(com.sonora.musiclocal.R.string.tab_videos),
}

data class PlaybackState(
  val currentSong: Song? = null,
  val queue: List<Song> = emptyList(),
  val currentIndex: Int = -1,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val repeatMode: RepeatMode = RepeatMode.OFF,
  val sleepTimerRemainingMs: Long? = null,
)

/**
 * Per-song real-time audio processing settings.
 */
data class SongAudioConfig(
  val songId: Long,
  val stableUri: String = "",
  val amplificationLevel: Int = DEFAULT_AMPLIFICATION_LEVEL,
  val distortionEnabled: Boolean = false,
  val distortionIntensity: Int = DEFAULT_DISTORTION_INTENSITY,
  val updatedAt: Long = 0L,
) {
  val isDefault: Boolean
    get() = amplificationLevel == DEFAULT_AMPLIFICATION_LEVEL && !distortionEnabled

  fun effectiveGainDb(): Float = levelToDb(amplificationLevel)

  companion object {
    const val MIN_AMPLIFICATION_LEVEL = 0
    const val MAX_AMPLIFICATION_LEVEL = 100
    const val DEFAULT_AMPLIFICATION_LEVEL = 0
    const val MAX_AMPLIFICATION_DB = 36.0f

    const val MIN_DISTORTION_INTENSITY = 0
    const val MAX_DISTORTION_INTENSITY = 100
    const val DEFAULT_DISTORTION_INTENSITY = 40

    val QUICK_AMPLIFICATION_LEVELS = listOf(0, 20, 30, 60, 100)

    fun defaultFor(songId: Long, stableUri: String = ""): SongAudioConfig =
      SongAudioConfig(
        songId = songId,
        stableUri = stableUri,
        amplificationLevel = DEFAULT_AMPLIFICATION_LEVEL,
        distortionEnabled = false,
        distortionIntensity = DEFAULT_DISTORTION_INTENSITY,
      )

    fun levelToDb(level: Int): Float {
      val clamped = level.coerceIn(MIN_AMPLIFICATION_LEVEL, MAX_AMPLIFICATION_LEVEL)
      return (clamped / MAX_AMPLIFICATION_LEVEL.toFloat()) * MAX_AMPLIFICATION_DB
    }

    fun levelToLinearGain(level: Int): Float {
      val db = levelToDb(level)
      return if (db <= 0f) 1.0f else 10.0.pow((db / 20.0)).toFloat()
    }
  }
}
