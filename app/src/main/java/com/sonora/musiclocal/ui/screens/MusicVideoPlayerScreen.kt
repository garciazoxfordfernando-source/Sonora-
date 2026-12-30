package com.sonora.musiclocal.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.video.VideoColorSyncMath
import com.sonora.musiclocal.player.video.VideoFrameColorSampler
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import com.sonora.musiclocal.ui.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Fullscreen local video player connected directly to Sonora's single existing [ExoPlayer]
 * inside `PlaybackService`.
 *
 * - Automatically enables edge visualization ONLY when [MusicVideoItem.isRecognizedMusicVideo]
 *   is true and `settings.musicVideosEnabled` is enabled (normal/silent videos stay clean).
 * - Samples downscaled `28x28` frames ONLY when Video Color Sync is enabled and video is playing,
 *   adapting sample rate automatically under slow extraction or low-memory conditions.
 */
@Composable
fun MusicVideoPlayerScreen(
  video: MusicVideoItem,
  playbackState: PlaybackState,
  settings: MusicVisualizationSettings,
  onAttachTextureView: (TextureView?) -> Unit,
  onDetachTextureView: (TextureView?) -> Unit,
  onSampledPalette: (EdgeVisualPalette?) -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onToggleReactiveLighting: () -> Unit,
  onToggleVideoColorSync: () -> Unit,
  onPickAnotherVideo: () -> Unit,
  onOpenVisualizationSettings: () -> Unit,
  onClose: () -> Unit,
  selectedEffect: VisualizerEffect = VisualizerEffect.EQUALIZER_3D,
  onSelectEffect: (VisualizerEffect) -> Unit = {},
  onManualClassify: (VideoClassification) -> Unit = {},
  isMusicalRainbowActive: Boolean = false,
  modifier: Modifier = Modifier,
) {
  BackHandler { onClose() }

  val context = LocalContext.current
  val activityManager = remember {
    context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
  }
  val memoryInfo = remember { ActivityManager.MemoryInfo() }
  val sampler = remember { VideoFrameColorSampler() }
  var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

  // Release TextureView & sampler cleanly when closing or changing video
  DisposableEffect(video.uri) {
    onDispose {
      onSampledPalette(null)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      textureViewRef?.let { onDetachTextureView(it) }
      textureViewRef = null
      sampler.release()
      onSampledPalette(null)
    }
  }

  // Adaptive Video Color Sync sampling loop — runs only for recognized playing music videos when Sync or Arcoíris Musical is ON
  val shouldSampleColors =
    settings.musicVideosEnabled &&
      (settings.videoColorSyncEnabled || isMusicalRainbowActive) &&
      video.isRecognizedMusicVideo &&
      playbackState.isPlaying

  LaunchedEffect(shouldSampleColors, settings.colorUpdateSpeed, video.uri, textureViewRef) {
    val tv = textureViewRef
    if (!shouldSampleColors || tv == null) return@LaunchedEffect
    while (isActive) {
      val palette = sampler.samplePalette(tv)
      if (palette != null) {
        onSampledPalette(palette)
      }
      val isLowMem =
        runCatching {
          activityManager?.getMemoryInfo(memoryInfo)
          memoryInfo.lowMemory
        }.getOrDefault(false)
      val intervalMs =
        VideoColorSyncMath.computeSampleIntervalMs(
          colorUpdateSpeed = settings.colorUpdateSpeed,
          lastExtractionDurationMs = sampler.lastExtractionDurationMs,
          isLowMemory = isLowMem,
        )
      delay(intervalMs)
    }
  }

  var isScrubbing by remember { mutableStateOf(false) }
  var scrubFraction by remember { mutableFloatStateOf(0f) }
  val durationMs = playbackState.durationMs.takeIf { it > 0L } ?: video.durationMs
  val currentPosFraction =
    if (durationMs > 0L) (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    else 0f
  val displayFraction = if (isScrubbing) scrubFraction else currentPosFraction

  val aspectRatio =
    if (video.width > 0 && video.height > 0) {
      (video.width.toFloat() / video.height.toFloat()).coerceIn(0.45f, 2.4f)
    } else {
      16f / 9f
    }

  val (badgeIcon, badgeLabel, badgeColor) =
    when (video.classification) {
      VideoClassification.MUSIC_VIDEO ->
        Triple(Icons.Rounded.MusicNote, if (video.isManualClassification) "Vídeo musical (manual)" else "Vídeo musical reconocido", Color(0xFFFF2DAF))
      VideoClassification.PENDING_CLASSIFICATION ->
        Triple(Icons.Rounded.HelpOutline, "Pendiente de clasificación", Color(0xFF38BDF8))
      VideoClassification.NORMAL_VIDEO ->
        Triple(Icons.Rounded.Videocam, "Vídeo no musical", Color(0xFF94A3B8))
      VideoClassification.NO_AUDIO_VIDEO ->
        Triple(Icons.Rounded.VolumeOff, "Sin pista de audio", Color(0xFFF59E0B))
    }

  Box(
    modifier = modifier.fillMaxSize().background(Color.Black).testTag("music_video_player_screen"),
  ) {
    // Video surface bound directly to Sonora's single ExoPlayer
    AndroidView(
      factory = { ctx ->
        TextureView(ctx).apply {
          keepScreenOn = true
          surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {
              override fun onSurfaceTextureAvailable(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
              ) {
                onAttachTextureView(this@apply)
              }

              override fun onSurfaceTextureSizeChanged(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
              ) = Unit

              override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                onDetachTextureView(this@apply)
                return true
              }

              override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
          textureViewRef = this
          if (isAvailable) {
            onAttachTextureView(this)
          }
        }
      },
      update = { view ->
        if (textureViewRef !== view) {
          textureViewRef = view
        }
      },
      modifier =
        Modifier
          .align(Alignment.Center)
          .fillMaxWidth()
          .aspectRatio(aspectRatio)
          .testTag("video_texture_view"),
    )

    // Top scrim + controls
    Column(
      modifier =
        Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
            )
          )
          .statusBarsPadding()
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("video_player_close_btn"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Cerrar reproductor de vídeo",
            tint = Color.White,
          )
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
          Text(
            text = video.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = video.classificationReason,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onPickAnotherVideo,
          modifier = Modifier.testTag("video_player_change_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = "Elegir otro vídeo",
            tint = Color.White,
          )
        }
        IconButton(
          onClick = onOpenVisualizationSettings,
          modifier = Modifier.testTag("video_player_settings_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = "Abrir ajustes Music Visualization",
            tint = Color.White,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = badgeColor.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.7f)),
        modifier = Modifier.padding(start = 12.dp).testTag("video_classification_badge"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(badgeIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
        }
      }
    }

    // Bottom scrim + transport + independent toggles
    Column(
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
            )
          )
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Manual classification controls when pending or user wants to correct classification
      if (video.isPendingClassification) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          VideoFeatureChip(
            label = "Marcar como musical",
            icon = Icons.Rounded.Check,
            active = true,
            onClick = { onManualClassify(VideoClassification.MUSIC_VIDEO) },
            testTag = "video_classify_as_music_btn",
            modifier = Modifier.weight(1f),
          )
          VideoFeatureChip(
            label = "No musical",
            icon = Icons.Rounded.Videocam,
            active = false,
            onClick = { onManualClassify(VideoClassification.NORMAL_VIDEO) },
            testTag = "video_classify_as_normal_btn",
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Independent quick toggles & live 12-effect switcher for recognized music videos
      if (video.isRecognizedMusicVideo) {
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth().testTag("video_player_effects_row"),
        ) {
          items(VisualizerEffect.entries, key = { it.name }) { fx ->
            val active = selectedEffect == fx
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (active) Color(0xFFFF2DAF).copy(alpha = 0.34f) else Color.White.copy(alpha = 0.1f),
              border = BorderStroke(
                width = 1.dp,
                color = if (active) Color(0xFFFF86E5) else Color.White.copy(alpha = 0.22f),
              ),
              modifier =
                Modifier
                  .heightIn(min = 48.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable(role = Role.RadioButton) { onSelectEffect(fx) }
                  .testTag("video_effect_chip_${fx.name.lowercase()}"),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              ) {
                Text(
                  text = fx.displayName,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                  color = Color.White,
                  maxLines = 1,
                )
              }
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          VideoFeatureChip(
            label = if (settings.reactiveLightingEnabled) "Luz reactiva: ON" else "Luz reactiva: OFF",
            icon = Icons.Rounded.AutoAwesome,
            active = settings.reactiveLightingEnabled,
            onClick = onToggleReactiveLighting,
            testTag = "video_toggle_reactive_lighting",
            modifier = Modifier.weight(1f),
          )
          VideoFeatureChip(
            label = if (settings.videoColorSyncEnabled) "Color vídeo: ON" else "Color vídeo: OFF",
            icon = Icons.Rounded.ColorLens,
            active = settings.videoColorSyncEnabled,
            onClick = onToggleVideoColorSync,
            testTag = "video_toggle_color_sync",
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Seek bar
      Slider(
        value = displayFraction,
        onValueChange = { fraction ->
          isScrubbing = true
          scrubFraction = fraction
        },
        onValueChangeFinished = {
          if (durationMs > 0L) {
            onSeekTo((scrubFraction * durationMs).toLong())
          }
          isScrubbing = false
        },
        colors = SliderDefaults.colors(
          thumbColor = Color.White,
          activeTrackColor = Color(0xFFFF2DAF),
          inactiveTrackColor = Color.White.copy(alpha = 0.28f),
        ),
        modifier = Modifier.fillMaxWidth().testTag("video_player_seek_slider"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = formatDuration((displayFraction * durationMs).toLong()),
          style = MaterialTheme.typography.labelSmall,
          color = Color.White.copy(alpha = 0.8f),
        )
        Surface(
          shape = CircleShape,
          color = Color.White,
          modifier =
            Modifier
              .size(56.dp)
              .clip(CircleShape)
              .clickable(role = Role.Button, onClick = onTogglePlayPause)
              .testTag("video_player_play_pause_btn"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector =
                if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (playbackState.isPlaying) "Pausar vídeo" else "Reproducir vídeo",
              tint = Color.Black,
              modifier = Modifier.size(30.dp),
            )
          }
        }
        Text(
          text = formatDuration(durationMs),
          style = MaterialTheme.typography.labelSmall,
          color = Color.White.copy(alpha = 0.8f),
        )
      }
      Spacer(modifier = Modifier.height(2.dp))
    }
  }
}

@Composable
private fun VideoFeatureChip(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  active: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (active) Color(0xFFFF2DAF).copy(alpha = 0.26f) else Color.White.copy(alpha = 0.1f),
    border = BorderStroke(
      width = 1.dp,
      color = if (active) Color(0xFFFF2DAF).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.25f),
    ),
    modifier =
      modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(role = Role.Switch, onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (active) Color(0xFFFF86E5) else Color.White.copy(alpha = 0.72f),
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
