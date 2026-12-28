package com.sonora.system.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemContract
import com.sonora.system.data.SystemVideoDatabase
import com.sonora.system.engine.SonoraSystemSessionBridge
import com.sonora.system.engine.SystemPcmAudioAnalyzerProcessor
import com.sonora.system.engine.SystemVideoClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@UnstableApi
class SystemVideoPlayerActivity : ComponentActivity() {

  private var player: ExoPlayer? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val hostVerify =
      SonoraSignatureVerifier.verifyPackage(
        context = this,
        targetPackageName = SonoraSystemContract.SONORA_PACKAGE_NAME,
      )
    if (!hostVerify.packageInstalled || !hostVerify.isSignatureValid) {
      finish()
      return
    }

    val videoUriStr = intent?.getStringExtra(SonoraSystemContract.EXTRA_VIDEO_URI).orEmpty()
    val videoTitle = intent?.getStringExtra(SonoraSystemContract.EXTRA_VIDEO_TITLE) ?: "Vídeo"
    val pcmProcessor = SystemPcmAudioAnalyzerProcessor()

    val renderersFactory =
      object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(pcmProcessor))
            .build()
        }
      }

    val exoPlayer =
      ExoPlayer.Builder(this, renderersFactory)
        .build()
        .also { player = it }

    if (videoUriStr.isNotBlank()) {
      exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(videoUriStr)))
      exoPlayer.prepare()
      exoPlayer.playWhenReady = true
    }

    SonoraSystemSessionBridge.onControlCommandListener = { command, argument ->
      when (command) {
        SonoraSystemContract.CMD_TOGGLE_PLAY_PAUSE -> {
          runOnUiThread {
            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
          }
          true
        }
        SonoraSystemContract.CMD_STOP_PLAYBACK, SonoraSystemContract.CMD_RELEASE_SESSION -> {
          runOnUiThread { exoPlayer.pause() }
          true
        }
        SonoraSystemContract.CMD_SEEK_TO_MS -> {
          val pos = argument.toLongOrNull()
          if (pos == null) {
            false
          } else {
            runOnUiThread { exoPlayer.seekTo(pos.coerceAtLeast(0L)) }
            true
          }
        }
        else -> false
      }
    }

    setContent {
      MaterialTheme(
        colorScheme =
          darkColorScheme(
            primary = Color(0xFF9C8CFF),
            background = Color.Black,
            surface = Color(0xFF101222),
          )
      ) {
        SystemVideoPlayerScreen(
          videoUri = videoUriStr,
          title = videoTitle,
          exoPlayer = exoPlayer,
          onBack = { finish() },
        )
      }
    }
  }

  override fun onDestroy() {
    SonoraSystemSessionBridge.onControlCommandListener = null
    SonoraSystemSessionBridge.publishSessionClosed()
    player?.release()
    player = null
    super.onDestroy()
  }
}

@Composable
private fun SystemVideoPlayerScreen(
  videoUri: String,
  title: String,
  exoPlayer: ExoPlayer,
  onBack: () -> Unit,
) {
  var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
  var posMs by remember { mutableLongStateOf(0L) }
  var durMs by remember { mutableLongStateOf(0L) }
  var isRecognizedMusicVideo by remember { mutableStateOf(false) }
  var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
  val context = androidx.compose.ui.platform.LocalContext.current

  LaunchedEffect(videoUri) {
    if (videoUri.isNotBlank()) {
      isRecognizedMusicVideo =
        withContext(Dispatchers.IO) {
          val stored = SystemVideoDatabase.get(context).videoDao().getByUri(videoUri)
          stored?.classification == SystemVideoClassifier.CLASS_MUSIC_VIDEO
        }
    }
  }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
          SonoraSystemSessionBridge.publishPlaybackState(
            isPlaying = playing,
            videoTitle = title,
            videoUri = videoUri,
            positionMs = exoPlayer.currentPosition,
            durationMs = exoPlayer.duration.coerceAtLeast(0L),
            isRecognizedMusicVideo = isRecognizedMusicVideo,
          )
        }
      }
    exoPlayer.addListener(listener)
    onDispose { exoPlayer.removeListener(listener) }
  }

  LaunchedEffect(exoPlayer, isRecognizedMusicVideo) {
    var colorTick = 0
    while (true) {
      posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      durMs = exoPlayer.duration.coerceAtLeast(0L)
      SonoraSystemSessionBridge.publishPlaybackState(
        isPlaying = exoPlayer.isPlaying,
        videoTitle = title,
        videoUri = videoUri,
        positionMs = posMs,
        durationMs = durMs,
        isRecognizedMusicVideo = isRecognizedMusicVideo,
      )
      // Muestreo ligero de color dominante cada ~750ms cuando el vídeo está activo
      colorTick++
      if (colorTick % 3 == 0 && exoPlayer.isPlaying) {
        val tv = textureViewRef
        if (tv != null && tv.isAvailable) {
          val bmp = runCatching { tv.getBitmap(24, 24) }.getOrNull()
          if (bmp != null) {
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            val count = bmp.width * bmp.height
            for (y in 0 until bmp.height) {
              for (x in 0 until bmp.width) {
                val p = bmp.getPixel(x, y)
                rSum += AndroidColor.red(p)
                gSum += AndroidColor.green(p)
                bSum += AndroidColor.blue(p)
              }
            }
            bmp.recycle()
            if (count > 0) {
              val primary = AndroidColor.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
              val secondary = AndroidColor.rgb(
                ((rSum / count) * 0.72 + 50).toInt().coerceIn(0, 255),
                ((gSum / count) * 0.72 + 40).toInt().coerceIn(0, 255),
                ((bSum / count) * 0.90 + 60).toInt().coerceIn(0, 255),
              )
              val accent = AndroidColor.rgb(
                ((rSum / count) * 0.55 + 95).toInt().coerceIn(0, 255),
                ((gSum / count) * 0.75 + 75).toInt().coerceIn(0, 255),
                ((bSum / count) * 0.95 + 45).toInt().coerceIn(0, 255),
              )
              SonoraSystemSessionBridge.publishPalette(primary, secondary, accent, accent)
            }
          }
        }
      }
      delay(250L)
    }
  }

  Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    AndroidView(
      factory = { ctx ->
        TextureView(ctx).also { tv ->
          textureViewRef = tv
          exoPlayer.setVideoTextureView(tv)
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Top bar
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 8.dp, vertical = 6.dp)
          .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Volver",
          tint = Color.White,
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          color = Color.White,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (isRecognizedMusicVideo) "Videoclip · Audio conectado a Sonora" else "Sonora System",
          color = Color.White.copy(alpha = 0.75f),
          style = MaterialTheme.typography.labelSmall,
        )
      }
    }

    // Bottom transport controls
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .background(Color.Black.copy(alpha = 0.55f))
          .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
      val safeDur = durMs.coerceAtLeast(1L).toFloat()
      Slider(
        value = (posMs.toFloat() / safeDur).coerceIn(0f, 1f),
        onValueChange = { frac -> exoPlayer.seekTo((frac * safeDur).toLong()) },
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(4.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = { exoPlayer.seekTo(0L) }) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Reiniciar vídeo", tint = Color.White)
        }
        IconButton(onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }) {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pausar" else "Reproducir",
            tint = Color.White,
          )
        }
      }
    }
  }
}
