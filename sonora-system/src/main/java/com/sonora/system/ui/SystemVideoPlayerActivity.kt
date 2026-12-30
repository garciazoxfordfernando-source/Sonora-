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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemContract
import com.sonora.system.data.MediaContinuityEntity
import com.sonora.system.data.PlaybackHistoryEntity
import com.sonora.system.data.SystemVideoDatabase
import com.sonora.system.engine.AudioEnhancementEngine
import com.sonora.system.engine.SonoraSystemSessionBridge
import com.sonora.system.engine.SystemPcmAudioAnalyzerProcessor
import com.sonora.system.engine.SystemVideoClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class SystemVideoPlayerActivity : ComponentActivity() {

  private var player: ExoPlayer? = null
  private var pcmProcessor: SystemPcmAudioAnalyzerProcessor? = null
  private var videoUriStr: String = ""
  private var videoTitle: String = "Vídeo"
  private var sessionStartMs: Long = 0L
  private var lastSavedPosMs: Long = -1L
  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    videoUriStr = intent?.getStringExtra(SonoraSystemContract.EXTRA_VIDEO_URI).orEmpty()
    videoTitle = intent?.getStringExtra(SonoraSystemContract.EXTRA_VIDEO_TITLE) ?: "Vídeo"
    sessionStartMs = System.currentTimeMillis()
    val processor = SystemPcmAudioAnalyzerProcessor().also { pcmProcessor = it }

    val renderersFactory =
      object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(processor))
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
          runOnUiThread {
            exoPlayer.pause()
            persistContinuity(exoPlayer.currentPosition, exoPlayer.duration, force = true)
          }
          true
        }
        SonoraSystemContract.CMD_SEEK_TO_MS -> {
          val pos = argument.toLongOrNull()
          if (pos == null) {
            false
          } else {
            runOnUiThread {
              exoPlayer.seekTo(pos.coerceAtLeast(0L))
              persistContinuity(pos.coerceAtLeast(0L), exoPlayer.duration, force = true)
            }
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
          pcmProcessor = processor,
          onPersistContinuity = { pos, dur, force -> persistContinuity(pos, dur, force) },
          onBack = { finish() },
        )
      }
    }
  }

  private fun persistContinuity(posMs: Long, durMs: Long, force: Boolean) {
    if (videoUriStr.isBlank()) return
    val safePos = posMs.coerceAtLeast(0L)
    val safeDur = durMs.coerceAtLeast(0L)
    if (!force && lastSavedPosMs >= 0L && kotlin.math.abs(safePos - lastSavedPosMs) < 3_000L) {
      return
    }
    lastSavedPosMs = safePos
    val uri = videoUriStr
    val title = videoTitle
    ioScope.launch {
      val dao = SystemVideoDatabase.get(this@SystemVideoPlayerActivity).intelligenceDao()
      if (safeDur > 5_000L && safePos >= safeDur - 3_000L) {
        dao.deleteContinuity(uri)
      } else {
        dao.upsertContinuity(
          MediaContinuityEntity(
            mediaUri = uri,
            title = title,
            mediaType = "VIDEO",
            positionMs = safePos,
            durationMs = safeDur,
            updatedAtMs = System.currentTimeMillis(),
          )
        )
      }
    }
  }

  override fun onStop() {
    player?.let { p ->
      persistContinuity(p.currentPosition, p.duration, force = true)
      if (p.isPlaying) p.pause()
    }
    super.onStop()
  }

  override fun onDestroy() {
    val p = player
    if (p != null && videoUriStr.isNotBlank()) {
      val pos = p.currentPosition.coerceAtLeast(0L)
      val dur = p.duration.coerceAtLeast(0L)
      val playedMs = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
      val completed = dur > 3_000L && pos >= dur - 3_000L
      val uri = videoUriStr
      val title = videoTitle
      val db = SystemVideoDatabase.get(this)
      Thread {
        kotlinx.coroutines.runBlocking {
          if (playedMs >= 2_000L) {
            db.intelligenceDao().insertHistory(
              PlaybackHistoryEntity(
                mediaUri = uri,
                title = title,
                mediaType = "VIDEO",
                playedAtMs = System.currentTimeMillis(),
                durationPlayedMs = playedMs,
                completed = completed,
              )
            )
          }
          if (completed) {
            db.intelligenceDao().deleteContinuity(uri)
          } else if (pos > 2_000L) {
            db.intelligenceDao().upsertContinuity(
              MediaContinuityEntity(
                mediaUri = uri,
                title = title,
                mediaType = "VIDEO",
                positionMs = pos,
                durationMs = dur,
                updatedAtMs = System.currentTimeMillis(),
              )
            )
          }
        }
      }.start()
    }
    SonoraSystemSessionBridge.onControlCommandListener = null
    SonoraSystemSessionBridge.publishSessionClosed()
    player?.release()
    player = null
    pcmProcessor = null
    ioScope.cancel()
    super.onDestroy()
  }
}

@UnstableApi
@Composable
private fun SystemVideoPlayerScreen(
  videoUri: String,
  title: String,
  exoPlayer: ExoPlayer,
  pcmProcessor: SystemPcmAudioAnalyzerProcessor,
  onPersistContinuity: (Long, Long, Boolean) -> Unit,
  onBack: () -> Unit,
) {
  var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
  var posMs by remember { mutableLongStateOf(0L) }
  var durMs by remember { mutableLongStateOf(0L) }
  var isRecognizedMusicVideo by remember { mutableStateOf(false) }
  var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
  var normEnabled by remember { mutableStateOf(false) }
  var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
  var resumedFromMs by remember { mutableLongStateOf(0L) }
  val pixelBuffer = remember { IntArray(24 * 24) }
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var isStarted by remember {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
  }

  DisposableEffect(lifecycleOwner) {
    val obs = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isStarted = true
        Lifecycle.Event.ON_STOP -> isStarted = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
  }

  LaunchedEffect(videoUri) {
    if (videoUri.isNotBlank()) {
      val (isMusic, savedPos) =
        withContext(Dispatchers.IO) {
          val db = SystemVideoDatabase.get(context)
          val stored = db.videoDao().getByUri(videoUri)
          val cont = db.intelligenceDao().getContinuity(videoUri)
          val resumePos =
            if (cont != null && cont.positionMs > 3_000L && (cont.durationMs == 0L || cont.positionMs < cont.durationMs - 4_000L)) {
              cont.positionMs
            } else {
              0L
            }
          (stored?.classification == SystemVideoClassifier.CLASS_MUSIC_VIDEO) to resumePos
        }
      isRecognizedMusicVideo = isMusic
      if (savedPos > 0L) {
        resumedFromMs = savedPos
        exoPlayer.seekTo(savedPos)
      }
    }
  }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
          posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
          durMs = exoPlayer.duration.coerceAtLeast(0L)
          pcmProcessor.positionMsHint = posMs
          pcmProcessor.durationMsHint = durMs
          if (!playing) {
            onPersistContinuity(posMs, durMs, true)
          }
          SonoraSystemSessionBridge.publishPlaybackState(
            isPlaying = playing,
            videoTitle = title,
            videoUri = videoUri,
            positionMs = posMs,
            durationMs = durMs,
            isRecognizedMusicVideo = isRecognizedMusicVideo,
          )
        }
      }
    exoPlayer.addListener(listener)
    onDispose { exoPlayer.removeListener(listener) }
  }

  // Solo realiza polling, muestreo de color y guardado de continuidad mientras está activo y visible
  LaunchedEffect(exoPlayer, isPlaying, isStarted, isRecognizedMusicVideo) {
    if (!isStarted || !isPlaying) return@LaunchedEffect
    var colorTick = 0
    var saveTick = 0
    while (true) {
      posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      durMs = exoPlayer.duration.coerceAtLeast(0L)
      pcmProcessor.positionMsHint = posMs
      pcmProcessor.durationMsHint = durMs
      SonoraSystemSessionBridge.publishPlaybackState(
        isPlaying = true,
        videoTitle = title,
        videoUri = videoUri,
        positionMs = posMs,
        durationMs = durMs,
        isRecognizedMusicVideo = isRecognizedMusicVideo,
      )

      saveTick++
      if (saveTick % 20 == 0) {
        onPersistContinuity(posMs, durMs, false)
      }

      // Muestreo eficiente de color dominante cada ~750ms usando getPixels en bloque (cero asignaciones)
      colorTick++
      if (colorTick % 3 == 0) {
        val tv = textureViewRef
        if (tv != null && tv.isAvailable) {
          val bmp = runCatching { tv.getBitmap(24, 24) }.getOrNull()
          if (bmp != null) {
            val w = bmp.width
            val h = bmp.height
            val count = w * h
            if (count <= pixelBuffer.size && count > 0) {
              bmp.getPixels(pixelBuffer, 0, w, 0, 0, w, h)
              var rSum = 0L
              var gSum = 0L
              var bSum = 0L
              for (i in 0 until count) {
                val p = pixelBuffer[i]
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
              }
              val rAvg = (rSum / count).toInt()
              val gAvg = (gSum / count).toInt()
              val bAvg = (bSum / count).toInt()
              val primary = AndroidColor.rgb(rAvg, gAvg, bAvg)
              val secondary = AndroidColor.rgb(
                (rAvg * 0.72 + 50).toInt().coerceIn(0, 255),
                (gAvg * 0.72 + 40).toInt().coerceIn(0, 255),
                (bAvg * 0.90 + 60).toInt().coerceIn(0, 255),
              )
              val accent = AndroidColor.rgb(
                (rAvg * 0.55 + 95).toInt().coerceIn(0, 255),
                (gAvg * 0.75 + 75).toInt().coerceIn(0, 255),
                (bAvg * 0.95 + 45).toInt().coerceIn(0, 255),
              )
              SonoraSystemSessionBridge.publishPalette(primary, secondary, accent, accent)
            }
            bmp.recycle()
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
          text =
            buildString {
              append(if (isRecognizedMusicVideo) "Videoclip · Conectado a Sonora" else "Sonora System")
              if (resumedFromMs > 0L) append(" · Reanudado ${resumedFromMs / 1000}s")
            },
          color = Color.White.copy(alpha = 0.78f),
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
          .background(Color.Black.copy(alpha = 0.62f))
          .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
      val safeDur = durMs.coerceAtLeast(1L).toFloat()
      Slider(
        value = (posMs.toFloat() / safeDur).coerceIn(0f, 1f),
        onValueChange = { frac ->
          val target = (frac * safeDur).toLong()
          posMs = target
          exoPlayer.seekTo(target)
        },
        onValueChangeFinished = {
          onPersistContinuity(posMs, durMs, true)
        },
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(4.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
          onClick = {
            val next = AudioEnhancementEngine.nextPresetSpeed(playbackSpeed)
            playbackSpeed = next
            exoPlayer.playbackParameters = PlaybackParameters(next)
          },
          modifier = Modifier.testTag("system_video_speed_btn"),
        ) {
          Text(
            text = "${playbackSpeed}x",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = { exoPlayer.seekTo(0L); onPersistContinuity(0L, durMs, true) }) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Reiniciar vídeo", tint = Color.White)
          }
          IconButton(
            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
            modifier = Modifier.testTag("system_video_play_pause_btn"),
          ) {
            if (isPlaying) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(Modifier.width(4.dp).height(18.dp).background(Color.White, RoundedCornerShape(1.dp)))
                Box(Modifier.width(4.dp).height(18.dp).background(Color.White, RoundedCornerShape(1.dp)))
              }
            } else {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Reproducir",
                tint = Color.White,
                modifier = Modifier.size(28.dp),
              )
            }
          }
        }

        TextButton(
          onClick = {
            val next = !normEnabled
            normEnabled = next
            pcmProcessor.setNormalizationGain(if (next) 1.25f else 1.0f)
          },
          modifier = Modifier.testTag("system_video_norm_btn"),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (normEnabled) Color(0xFF9C8CFF).copy(alpha = 0.35f) else Color.Transparent,
          ) {
            Text(
              text = if (normEnabled) "Norm ON" else "Norm",
              color = Color.White,
              style = MaterialTheme.typography.labelMedium,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }
    }
  }
}
