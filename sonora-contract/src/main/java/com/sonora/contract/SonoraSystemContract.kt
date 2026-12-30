package com.sonora.contract

/**
 * Constantes compartidas de identidad, versionado, capacidades y protocolo IPC
 * entre la APK principal Sonora y la APK complementaria independiente Sonora System.
 */
object SonoraSystemContract {
  const val SONORA_PACKAGE_NAME = "com.sonora.musiclocal"
  const val SYSTEM_PACKAGE_NAME = "com.sonora.system"

  const val ACTION_BIND_MEDIA_ENGINE = "com.sonora.system.action.BIND_MEDIA_ENGINE"
  const val ACTION_OPEN_VIDEO_LIBRARY = "com.sonora.system.action.OPEN_VIDEO_LIBRARY"
  const val ACTION_OPEN_VIDEO_PLAYER = "com.sonora.system.action.OPEN_VIDEO_PLAYER"

  const val EXTRA_VIDEO_URI = "com.sonora.system.extra.VIDEO_URI"
  const val EXTRA_VIDEO_TITLE = "com.sonora.system.extra.VIDEO_TITLE"
  const val EXTRA_PREFERRED_EFFECT = "com.sonora.system.extra.PREFERRED_EFFECT"

  // Versionado coordinado del protocolo IPC
  const val PROTOCOL_VERSION = 1
  const val MIN_COMPATIBLE_PROTOCOL_VERSION = 1
  const val MAX_COMPATIBLE_PROTOCOL_VERSION = 1

  const val MIN_COMPATIBLE_SYSTEM_VERSION_CODE = 1L
  const val MAX_COMPATIBLE_SYSTEM_VERSION_CODE = 999L
  const val RECOMMENDED_SYSTEM_VERSION_CODE = 1L
  const val RECOMMENDED_SYSTEM_VERSION_NAME = "1.0.0"

  // Comandos seguros soportados vía IPC
  const val CMD_TOGGLE_PLAY_PAUSE = "TOGGLE_PLAY_PAUSE"
  const val CMD_STOP_PLAYBACK = "STOP_PLAYBACK"
  const val CMD_SEEK_TO_MS = "SEEK_TO_MS"
  const val CMD_RELEASE_SESSION = "RELEASE_SESSION"

  // Eventos enviados al callback
  const val EVENT_SESSION_CLOSED = "SESSION_CLOSED"
  const val EVENT_MEDIA_ERROR = "MEDIA_ERROR"
  const val EVENT_LIBRARY_UPDATED = "LIBRARY_UPDATED"

  // Capacidades declaradas por Sonora System
  const val CAPABILITY_VIDEO_LIBRARY = "video_library"
  const val CAPABILITY_VIDEO_CLASSIFIER = "video_classifier"
  const val CAPABILITY_VIDEO_PLAYER = "video_player"
  const val CAPABILITY_VIDEO_AUDIO_ANALYSIS = "video_audio_analysis"
  const val CAPABILITY_COLOR_SYNC = "color_sync"
  const val CAPABILITY_SMART_AUDIO_INTELLIGENCE = "smart_audio_intelligence"
  const val CAPABILITY_AUDIO_ENHANCEMENT = "audio_enhancement"
  const val CAPABILITY_SMART_LIBRARY = "smart_library"
  const val CAPABILITY_INTELLIGENCE_DB = "intelligence_db"
  const val CAPABILITY_VISUALIZATION_INTELLIGENCE = "visualization_intelligence"
  const val CAPABILITY_MEDIA_CONTINUITY = "media_continuity"

  val ALL_CAPABILITIES: Set<String> =
    setOf(
      CAPABILITY_VIDEO_LIBRARY,
      CAPABILITY_VIDEO_CLASSIFIER,
      CAPABILITY_VIDEO_PLAYER,
      CAPABILITY_VIDEO_AUDIO_ANALYSIS,
      CAPABILITY_COLOR_SYNC,
      CAPABILITY_SMART_AUDIO_INTELLIGENCE,
      CAPABILITY_AUDIO_ENHANCEMENT,
      CAPABILITY_SMART_LIBRARY,
      CAPABILITY_INTELLIGENCE_DB,
      CAPABILITY_VISUALIZATION_INTELLIGENCE,
      CAPABILITY_MEDIA_CONTINUITY,
    )

  /**
   * Digest SHA-256 opcional de certificado de release fijado en compilación.
   * Cuando está vacío, la verificación exige coincidencia exacta con la firma propia
   * de la APK de Sonora/Sonora System instalada (impide APKs suplantadas de terceros).
   */
  const val PINNED_RELEASE_CERT_SHA256 = ""

  // Layout compacto de snapshot audiovisual para los 12 efectos visuales (cero Parcelables por frame)
  const val SNAPSHOT_IDX_BASS = 0
  const val SNAPSHOT_IDX_MID = 1
  const val SNAPSHOT_IDX_HIGH = 2
  const val SNAPSHOT_IDX_OVERALL = 3
  const val SNAPSHOT_IDX_IMPACT = 4
  const val SNAPSHOT_IDX_VOCAL = 5
  const val SNAPSHOT_IDX_RHYTHM = 6
  const val SNAPSHOT_IDX_TEMPO_BPM = 7
  const val SNAPSHOT_IDX_TEMPO_PHASE = 8
  const val SNAPSHOT_IDX_MELODY = 9
  const val SNAPSHOT_IDX_MELODY_PITCH = 10
  const val SNAPSHOT_IDX_ENERGY = 11
  const val SNAPSHOT_IDX_TRANSITION = 12
  const val SNAPSHOT_IDX_ENDING_FADE = 13
  const val SNAPSHOT_BANDS_OFFSET = 14
  const val SNAPSHOT_BAND_COUNT = 12
  const val SNAPSHOT_SEGMENTS_OFFSET = 26
  const val SNAPSHOT_SEGMENT_COUNT = 24
  const val AUDIO_SNAPSHOT_SIZE = SNAPSHOT_SEGMENTS_OFFSET + SNAPSHOT_SEGMENT_COUNT

  // Extensión compatible v2: inteligencia de visualización (sin romper clientes de tamaño 50)
  const val SNAPSHOT_IDX_RHYTHM_PATTERN = 50
  const val SNAPSHOT_IDX_INTENSITY_DELTA = 51
  const val SNAPSHOT_IDX_ANTICIPATION = 52
  const val SNAPSHOT_IDX_BASS_PATTERN = 53
  const val SNAPSHOT_IDX_MID_PATTERN = 54
  const val SNAPSHOT_IDX_HIGH_PATTERN = 55
  const val SNAPSHOT_IDX_SEGMENT_CODE = 56
  const val SNAPSHOT_IDX_IS_SILENT = 57
  const val AUDIO_SNAPSHOT_V2_SIZE = 58
}
