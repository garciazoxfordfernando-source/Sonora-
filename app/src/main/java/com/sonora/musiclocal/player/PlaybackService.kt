package com.sonora.musiclocal.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.sonora.musiclocal.MainActivity
import com.sonora.musiclocal.data.local.preferences.PreferencesDataStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

  @Inject lateinit var audioSessionHolder: AudioSessionHolder
  @Inject lateinit var sonoraAudioProcessor: SonoraAudioProcessor
  @Inject lateinit var trackAudioConfigManager: TrackAudioConfigManager
  @Inject lateinit var edgeOverlayManager: EdgeOverlayManager
  @Inject lateinit var preferencesDataStore: PreferencesDataStore

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var mediaSession: MediaSession? = null

  private val playerListener =
    object : Player.Listener {
      override fun onAudioSessionIdChanged(audioSessionId: Int) {
        audioSessionHolder.updateSessionId(audioSessionId)
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val songId = mediaItem?.mediaId?.toLongOrNull()
        val stableUri = mediaItem?.localConfiguration?.uri?.toString()
        trackAudioConfigManager.onActiveTrackChanged(songId, stableUri)

        val player = mediaSession?.player as? ExoPlayer ?: return
        edgeOverlayManager.onTrackChanged()
        edgeOverlayManager.updateTrackProgress(player.currentPosition, player.duration)
        edgeOverlayManager.updatePlaybackState(
          playing = player.isPlaying,
          artworkUri = mediaItem?.mediaMetadata?.artworkUri?.toString(),
        )
        val sessionId = player.audioSessionId
        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
          audioSessionHolder.updateSessionId(sessionId)
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val player = mediaSession?.player as? ExoPlayer ?: return
        val sessionId = player.audioSessionId
        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
          val artUri =
            if (player.mediaItemCount == 0) null
            else player.currentMediaItem?.mediaMetadata?.artworkUri?.toString()
          edgeOverlayManager.updatePlaybackState(playing = false, artworkUri = artUri)
          if (playbackState == Player.STATE_IDLE && player.mediaItemCount == 0) {
            trackAudioConfigManager.onActiveTrackChanged(null, null)
          }
        } else {
          val currentItem = player.currentMediaItem
          if (currentItem != null) {
            trackAudioConfigManager.onActiveTrackChanged(
              songId = currentItem.mediaId.toLongOrNull(),
              stableUri = currentItem.localConfiguration?.uri?.toString(),
            )
          }
          edgeOverlayManager.updatePlaybackState(
            playing = player.isPlaying,
            artworkUri = currentItem?.mediaMetadata?.artworkUri?.toString(),
          )
          if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
            audioSessionHolder.updateSessionId(sessionId)
          }
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        val player = mediaSession?.player as? ExoPlayer ?: return
        edgeOverlayManager.updatePlaybackState(
          playing = isPlaying,
          artworkUri = player.currentMediaItem?.mediaMetadata?.artworkUri?.toString(),
        )
        val sessionId = player.audioSessionId
        if (isPlaying && sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
          audioSessionHolder.updateSessionId(sessionId)
        }
      }
    }

  override fun onCreate() {
    super.onCreate()

    val audioAttributes =
      AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    val renderersFactory =
      object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(sonoraAudioProcessor))
            .build()
        }
      }

    val player =
      ExoPlayer.Builder(this, renderersFactory)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    player.addListener(playerListener)
    serviceScope.launch {
      preferencesDataStore.audioEnhancementSettingsFlow.collect { settings ->
        player.pauseAtEndOfMediaItems = !settings.gaplessEnabled
      }
    }
    if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId > 0) {
      audioSessionHolder.updateSessionId(player.audioSessionId)
    }

    val openAppIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val sessionPendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    setMediaNotificationProvider(DefaultMediaNotificationProvider(this))

    mediaSession =
      MediaSession.Builder(this, player)
        .setSessionActivity(sessionPendingIntent)
        .build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
    mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      stopSelf()
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    edgeOverlayManager.onServiceDestroyed()
    trackAudioConfigManager.onActiveTrackChanged(null, null)
    audioSessionHolder.updateSessionId(C.AUDIO_SESSION_ID_UNSET)
    mediaSession?.run {
      player.removeListener(playerListener)
      player.release()
      release()
      mediaSession = null
    }
    super.onDestroy()
  }
}
