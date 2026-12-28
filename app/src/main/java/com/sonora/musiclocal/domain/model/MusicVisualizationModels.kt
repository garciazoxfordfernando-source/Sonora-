package com.sonora.musiclocal.domain.model

import androidx.compose.runtime.Immutable

/**
 * Classification result for a local video inspected strictly on-device without Internet or remote
 * services. A video is NEVER classified as [MUSIC_VIDEO] merely because it contains an audio track
 * or a specific container extension (MP4/MKV/MOV/WEBM).
 */
enum class VideoClassification {
  /** Confirmed musical content; linked in both Música and Vídeos musicales libraries. */
  MUSIC_VIDEO,

  /** Determined as non-musical content; excluded from both music libraries. */
  NORMAL_VIDEO,

  /** Insufficient evidence to decide automatically; awaits optional manual user confirmation. */
  PENDING_CLASSIFICATION,

  /** Contains no audio track; treated as non-musical and cannot drive audio-reactive lighting. */
  NO_AUDIO_VIDEO,
}

enum class VideoAccessStatus(val label: String) {
  AVAILABLE("Disponible"),
  MISSING("Archivo no encontrado"),
  PERMISSION_REVOKED("Permiso revocado"),
  ERROR("Error de lectura"),
}

enum class ImportItemStatus(val label: String) {
  PENDING("Pendiente"),
  PROCESSING("Procesando"),
  RECOGNIZING("Reconociendo"),
  CLASSIFIED("Clasificado"),
  IMPORTED("Incorporado"),
  ERROR("Error"),
}

@Immutable
data class ImportItemProgress(
  val uri: String,
  val displayName: String,
  val status: ImportItemStatus,
  val message: String = "",
  val classification: VideoClassification? = null,
)

@Immutable
data class ImportBatchState(
  val isRunning: Boolean = false,
  val label: String = "",
  val totalCount: Int = 0,
  val completedCount: Int = 0,
  val importedCount: Int = 0,
  val duplicatesSkipped: Int = 0,
  val pendingReviewCount: Int = 0,
  val errorCount: Int = 0,
  val items: List<ImportItemProgress> = emptyList(),
)

@Immutable
data class MusicVideoItem(
  val uri: String,
  val displayName: String,
  val title: String,
  val artist: String,
  val album: String,
  val genre: String,
  val durationMs: Long,
  val width: Int,
  val height: Int,
  val hasAudioTrack: Boolean,
  val audioMimeType: String,
  val videoMimeType: String,
  val sampleRateHz: Int,
  val channelCount: Int,
  val canProcessAudio: Boolean,
  val classification: VideoClassification,
  val classificationReason: String,
  val containerMimeType: String = "",
  val fileSizeBytes: Long = 0L,
  val contentFingerprint: String = "",
  val audioTrackCount: Int = if (hasAudioTrack) 1 else 0,
  val videoTrackCount: Int = 1,
  val isManualClassification: Boolean = false,
  val inMusicLibrary: Boolean = classification == VideoClassification.MUSIC_VIDEO,
  val inVideoLibrary: Boolean = classification == VideoClassification.MUSIC_VIDEO,
  val accessStatus: VideoAccessStatus = VideoAccessStatus.AVAILABLE,
  val lastAnalyzedAt: Long = 0L,
) {
  val isRecognizedMusicVideo: Boolean
    get() = classification == VideoClassification.MUSIC_VIDEO

  val isPendingClassification: Boolean
    get() = classification == VideoClassification.PENDING_CLASSIFICATION

  val isNonMusical: Boolean
    get() =
      classification == VideoClassification.NORMAL_VIDEO ||
        classification == VideoClassification.NO_AUDIO_VIDEO

  val isAccessible: Boolean
    get() = accessStatus == VideoAccessStatus.AVAILABLE

  val stableId: Long
    get() = -(uri.hashCode().toLong() and 0x7FFF_FFFFL).coerceAtLeast(1L)

  fun toMusicLibrarySong(): Song =
    Song(
      id = stableId,
      title = title.ifBlank { displayName.substringBeforeLast('.').ifBlank { "Vídeo musical" } },
      artist = artist.ifBlank { "Vídeo musical" },
      album = album.ifBlank { "Vídeos musicales" },
      albumId = 0L,
      durationMs = durationMs.coerceAtLeast(0L),
      contentUri = uri,
      albumArtUri = "",
      folderPath = "music_videos",
      folderName = "Vídeos musicales",
      mimeType = videoMimeType.ifBlank { containerMimeType.ifBlank { "video/mp4" } },
      sizeBytes = fileSizeBytes.coerceAtLeast(0L),
      dateAdded = if (lastAnalyzedAt > 0L) lastAnalyzedAt / 1000L else System.currentTimeMillis() / 1000L,
      trackNumber = 0,
      hasUnknownArtist = false,
      audioCategory = AudioCategory.MUSIC,
      isVideo = true,
      source = Song.SOURCE_MUSIC_VIDEO,
    )
}

/**
 * Persistent preferences for the MUSIC VISUALIZATION settings section.
 * Audio Reactive Lighting and Video Color Sync are strictly independent systems.
 */
@Immutable
data class MusicVisualizationSettings(
  // 7.1 Music Videos
  val musicVideosEnabled: Boolean = true,
  val musicRecognitionEnabled: Boolean = true,
  val allowCompatibleVideoPlayback: Boolean = true,
  val manualClassificationConfirmEnabled: Boolean = true,
  // 7.2 Audio Reactive Lighting
  val reactiveLightingEnabled: Boolean = true,
  val bassResponseEnabled: Boolean = true,
  val midResponseEnabled: Boolean = true,
  val highResponseEnabled: Boolean = true,
  val lightingIntensity: Float = DEFAULT_LIGHTING_INTENSITY,
  val lightingSmoothing: Float = DEFAULT_LIGHTING_SMOOTHING,
  // 7.3 Video Color Sync
  val videoColorSyncEnabled: Boolean = false,
  val colorUpdateSpeed: Float = DEFAULT_COLOR_UPDATE_SPEED,
  val colorTransitionSmoothness: Float = DEFAULT_COLOR_TRANSITION_SMOOTHNESS,
  val colorAdaptationIntensity: Float = DEFAULT_COLOR_ADAPTATION_INTENSITY,
  // 7.4 Additional Optional Visual Elements (pillars of 3D Equalizer remain mandatory when lighting is on)
  val backgroundGlowEnabled: Boolean = true,
  val borderLightingEnabled: Boolean = true,
  val particlesEnabled: Boolean = false,
  val reflectionsEnabled: Boolean = true,
  val decorativeElementsEnabled: Boolean = true,
) {
  fun clamped(): MusicVisualizationSettings =
    copy(
      lightingIntensity = lightingIntensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY),
      lightingSmoothing = lightingSmoothing.coerceIn(MIN_SMOOTHING, MAX_SMOOTHING),
      colorUpdateSpeed = colorUpdateSpeed.coerceIn(MIN_COLOR_SPEED, MAX_COLOR_SPEED),
      colorTransitionSmoothness =
        colorTransitionSmoothness.coerceIn(MIN_COLOR_SMOOTHNESS, MAX_COLOR_SMOOTHNESS),
      colorAdaptationIntensity =
        colorAdaptationIntensity.coerceIn(MIN_COLOR_ADAPTATION, MAX_COLOR_ADAPTATION),
    )

  /**
   * All 12 Sonora effects participate in Audio Reactive Lighting and Video Color Sync according
   * to each effect's own visual design.
   */
  fun supportsEnhancedLighting(@Suppress("UNUSED_PARAMETER") effect: VisualizerEffect): Boolean = true

  companion object {
    const val MIN_INTENSITY = 0.25f
    const val MAX_INTENSITY = 1.50f
    const val DEFAULT_LIGHTING_INTENSITY = 1.0f

    const val MIN_SMOOTHING = 0.10f
    const val MAX_SMOOTHING = 1.0f
    const val DEFAULT_LIGHTING_SMOOTHING = 0.58f

    const val MIN_COLOR_SPEED = 0.20f
    const val MAX_COLOR_SPEED = 1.0f
    const val DEFAULT_COLOR_UPDATE_SPEED = 0.55f

    const val MIN_COLOR_SMOOTHNESS = 0.15f
    const val MAX_COLOR_SMOOTHNESS = 1.0f
    const val DEFAULT_COLOR_TRANSITION_SMOOTHNESS = 0.65f

    const val MIN_COLOR_ADAPTATION = 0.0f
    const val MAX_COLOR_ADAPTATION = 1.0f
    const val DEFAULT_COLOR_ADAPTATION_INTENSITY = 0.85f

    val Default = MusicVisualizationSettings()
  }
}

/**
 * Zero-allocation frame snapshot holding smoothed reactive lighting intensities per frequency band.
 * Shared across `EQUALIZER_3D`, `NEON_GRID`, and `AURORA_FLOW`.
 */
class ReactiveLightingState {
  var bassGlow: Float = 0f
  var midGlow: Float = 0f
  var highGlow: Float = 0f
  var combinedGlow: Float = 0f
  var peakAccent: Float = 0f
  var hasSignal: Boolean = false

  fun clear() {
    bassGlow = 0f
    midGlow = 0f
    highGlow = 0f
    combinedGlow = 0f
    peakAccent = 0f
    hasSignal = false
  }

  /**
   * Computes a differentiated luminance response for a pillar/node located at normalized band
   * position [bandPosition] (0 = sub-bass/bass, 0.5 = mid, 1.0 = treble/high), blending active
   * bands cleanly when multiple frequencies play together.
   */
  fun luminanceForBandPosition(bandPosition: Float): Float {
    val p = bandPosition.coerceIn(0f, 1f)
    val wBass = (1f - (p / 0.55f)).coerceIn(0f, 1f)
    val wHigh = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
    val wMid = (1f - kotlin.math.abs(p - 0.5f) / 0.48f).coerceIn(0f, 1f)
    val sumW = (wBass + wMid + wHigh).coerceAtLeast(0.001f)
    val localBand = (bassGlow * wBass + midGlow * wMid + highGlow * wHigh) / sumW
    return (localBand * 0.72f + combinedGlow * 0.28f + peakAccent * 0.14f).coerceIn(0f, 1f)
  }
}
