package com.sonora.musiclocal.ui.util

import java.util.Locale

fun formatDuration(ms: Long): String {
  val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%d:%02d", minutes, seconds)
  }
}

fun formatAudioCodecLabel(mimeType: String, fallbackPath: String = ""): String {
  val mime = mimeType.trim().lowercase(Locale.US)
  return when {
    mime.contains("flac") -> "FLAC"
    mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
    mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> "M4A"
    mime.contains("ogg") || mime.contains("vorbis") -> "OGG"
    mime.contains("wav") || mime.contains("wave") -> "WAV"
    else -> {
      val ext = fallbackPath.substringAfterLast('.', "").uppercase(Locale.US)
      if (ext in setOf("MP3", "FLAC", "M4A", "OGG", "OGA", "WAV")) ext else ""
    }
  }
}
