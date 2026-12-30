package com.sonora.system.engine

import android.os.RemoteCallbackList
import com.sonora.contract.ISonoraSystemCallback
import com.sonora.contract.SonoraSystemContract
import kotlin.math.abs

/**
 * Puente en proceso dentro de Sonora System entre el reproductor de vídeo,
 * el analizador PCM y el servicio IPC AIDL que comunica con Sonora.
 * Optimizado para evitar tráfico IPC redundante cuando el estado no cambia.
 */
object SonoraSystemSessionBridge {
  private val lock = Any()
  private val latestSnapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE)
  private val callbacks = RemoteCallbackList<ISonoraSystemCallback>()

  @Volatile var isPlaybackActive: Boolean = false
    private set
  @Volatile var activeVideoTitle: String = ""
    private set
  @Volatile var activeVideoUri: String = ""
    private set
  @Volatile var activeDurationMs: Long = 0L
    private set
  @Volatile var activePositionMs: Long = 0L
    private set
  @Volatile var activeIsRecognizedMusicVideo: Boolean = false
    private set

  @Volatile var onControlCommandListener: ((command: String, argument: String) -> Boolean)? = null

  private var lastCallbackPushMs = 0L
  private var lastStatePushMs = 0L
  private var lastPushedPosMs = -1L

  fun registerCallback(callback: ISonoraSystemCallback) {
    callbacks.register(callback)
  }

  fun unregisterCallback(callback: ISonoraSystemCallback) {
    callbacks.unregister(callback)
  }

  fun copyLatestSnapshot(out: FloatArray): Boolean {
    if (out.size < SonoraSystemContract.AUDIO_SNAPSHOT_SIZE) return false
    val copyLen = minOf(out.size, latestSnapshot.size)
    synchronized(lock) {
      System.arraycopy(latestSnapshot, 0, out, 0, copyLen)
    }
    return isPlaybackActive
  }

  fun publishAudioSnapshot(snapshot: FloatArray) {
    if (snapshot.size < SonoraSystemContract.AUDIO_SNAPSHOT_SIZE) return
    val copyLen = minOf(snapshot.size, latestSnapshot.size)
    synchronized(lock) {
      System.arraycopy(snapshot, 0, latestSnapshot, 0, copyLen)
    }
    val now = System.currentTimeMillis()
    if (now - lastCallbackPushMs < 33L) return // ~30 Hz max IPC push para eficiencia de batería
    lastCallbackPushMs = now
    dispatchToCallbacks { cb -> cb.onAudioVisualFrame(latestSnapshot) }
  }

  fun publishPlaybackState(
    isPlaying: Boolean,
    videoTitle: String,
    videoUri: String,
    positionMs: Long,
    durationMs: Long,
    isRecognizedMusicVideo: Boolean,
  ) {
    val changedFlags =
      isPlaying != isPlaybackActive ||
        videoUri != activeVideoUri ||
        videoTitle != activeVideoTitle ||
        durationMs != activeDurationMs ||
        isRecognizedMusicVideo != activeIsRecognizedMusicVideo
    val now = System.currentTimeMillis()
    val significantPosMove = abs(positionMs - lastPushedPosMs) >= 1_000L
    if (!changedFlags && !significantPosMove && (now - lastStatePushMs) < 1_000L) {
      return
    }

    isPlaybackActive = isPlaying
    activeVideoTitle = videoTitle
    activeVideoUri = videoUri
    activePositionMs = positionMs
    activeDurationMs = durationMs
    activeIsRecognizedMusicVideo = isRecognizedMusicVideo
    lastStatePushMs = now
    lastPushedPosMs = positionMs

    dispatchToCallbacks { cb ->
      cb.onPlaybackStateChanged(
        isPlaying,
        videoTitle,
        videoUri,
        positionMs,
        durationMs,
        isRecognizedMusicVideo,
      )
    }
  }

  fun publishPalette(primaryArgb: Int, secondaryArgb: Int, accentArgb: Int, glowArgb: Int) {
    dispatchToCallbacks { cb ->
      cb.onVideoPaletteChanged(primaryArgb, secondaryArgb, accentArgb, glowArgb)
    }
  }

  fun publishSessionClosed() {
    isPlaybackActive = false
    lastPushedPosMs = -1L
    synchronized(lock) { latestSnapshot.fill(0f) }
    dispatchToCallbacks { cb ->
      cb.onPlaybackStateChanged(false, activeVideoTitle, activeVideoUri, 0L, 0L, false)
      cb.onSystemEvent(SonoraSystemContract.EVENT_SESSION_CLOSED, "Sesión de vídeo finalizada")
    }
  }

  fun dispatchCommand(command: String, argument: String): Boolean {
    return onControlCommandListener?.invoke(command, argument) ?: false
  }

  private inline fun dispatchToCallbacks(block: (ISonoraSystemCallback) -> Unit) {
    val count = callbacks.beginBroadcast()
    try {
      for (i in 0 until count) {
        runCatching { block(callbacks.getBroadcastItem(i)) }
      }
    } finally {
      callbacks.finishBroadcast()
    }
  }
}
