package com.sonora.musiclocal.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonora.musiclocal.domain.model.ImportBatchState
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.VideoAccessStatus
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.ui.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class VideoFilterOption(
  val label: String,
  val testTag: String,
) {
  MUSIC("Musicales", "videos_filter_music"),
  PENDING("Pendientes", "videos_filter_pending"),
  NORMAL("No musicales", "videos_filter_normal"),
  ALL("Todos", "videos_filter_all"),
}

private object VideoThumbnailCache {
  private const val MAX_ENTRIES = 32
  private val cache = LruCache<String, Bitmap>(MAX_ENTRIES)

  fun get(key: String): Bitmap? = cache.get(key)

  fun put(key: String, bitmap: Bitmap) {
    cache.put(key, bitmap)
  }
}

private fun loadVideoThumbnail(
  context: Context,
  uriString: String,
  durationMs: Long,
): Bitmap? {
  val retriever = MediaMetadataRetriever()
  return try {
    val uri = Uri.parse(uriString)
    retriever.setDataSource(context, uri)
    val frameTimeUs =
      if (durationMs > 2_000L) (durationMs / 4L).coerceAtMost(5_000L) * 1_000L else 0L
    val raw =
      retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        ?: return null
    val targetW = 192
    val targetH = 108
    if (raw.width > targetW * 2 || raw.height > targetH * 2) {
      val scale = maxOf(targetW.toFloat() / raw.width, targetH.toFloat() / raw.height)
      val scaledW = (raw.width * scale).toInt().coerceAtLeast(1)
      val scaledH = (raw.height * scale).toInt().coerceAtLeast(1)
      val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
      if (scaled !== raw) raw.recycle()
      scaled
    } else {
      raw
    }
  } catch (_: SecurityException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  } catch (_: RuntimeException) {
    null
  } finally {
    try {
      retriever.release()
    } catch (_: Exception) {
      // Ignore release failures on invalid handles
    }
  }
}

@Composable
fun VideosTabView(
  videos: List<MusicVideoItem>,
  isInspectingVideo: Boolean,
  bottomPadding: Dp,
  onAddVideos: () -> Unit,
  onPlayVideo: (MusicVideoItem) -> Unit,
  onRemoveVideo: (String) -> Unit,
  onManualClassify: (String, VideoClassification) -> Unit = { _, _ -> },
  importBatchState: ImportBatchState = ImportBatchState(),
  onDismissImportBanner: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var activeFilter by remember { mutableStateOf(VideoFilterOption.MUSIC) }

  val musicVideos = remember(videos) {
    videos.filter { it.classification == VideoClassification.MUSIC_VIDEO && it.inVideoLibrary }
  }
  val pendingVideos = remember(videos) {
    videos.filter { it.classification == VideoClassification.PENDING_CLASSIFICATION }
  }
  val normalVideos = remember(videos) {
    videos.filter { it.isNonMusical }
  }
  val musicCount = musicVideos.size
  val pendingCount = pendingVideos.size
  val normalCount = normalVideos.size

  val filteredVideos = remember(videos, activeFilter) {
    when (activeFilter) {
      VideoFilterOption.MUSIC -> musicVideos
      VideoFilterOption.PENDING -> pendingVideos
      VideoFilterOption.NORMAL -> normalVideos
      VideoFilterOption.ALL -> videos
    }
  }

  LazyColumn(
    contentPadding = PaddingValues(
      start = 16.dp,
      end = 16.dp,
      top = 12.dp,
      bottom = bottomPadding,
    ),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = modifier.fillMaxSize().testTag("videos_list"),
  ) {
    item(key = "videos_header") {
      VideosHeaderCard(
        totalCount = musicCount,
        pendingCount = pendingCount,
        isInspectingVideo = isInspectingVideo,
        onAddVideos = onAddVideos,
      )
    }

    if (importBatchState.isRunning || importBatchState.label.isNotBlank()) {
      item(key = "videos_import_banner") {
        ImportBatchBanner(
          state = importBatchState,
          onDismiss = onDismissImportBanner,
        )
      }
    }

    if (videos.isNotEmpty()) {
      item(key = "videos_filters") {
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          items(VideoFilterOption.entries, key = { it.name }) { option ->
            val count =
              when (option) {
                VideoFilterOption.MUSIC -> musicCount
                VideoFilterOption.PENDING -> pendingCount
                VideoFilterOption.NORMAL -> normalCount
                VideoFilterOption.ALL -> videos.size
              }
            FilterChip(
              selected = activeFilter == option,
              onClick = { activeFilter = option },
              label = {
                Text(
                  text = "${option.label} ($count)",
                  maxLines = 1,
                )
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag(option.testTag),
            )
          }
        }
      }
    }

    if (videos.isEmpty()) {
      item(key = "videos_empty") {
        VideosEmptyState(
          isInspectingVideo = isInspectingVideo,
          onAddVideos = onAddVideos,
        )
      }
    } else if (filteredVideos.isEmpty()) {
      item(key = "videos_filter_empty") {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Movie,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(36.dp),
            )
            Text(
              text =
                if (activeFilter == VideoFilterOption.MUSIC && pendingCount > 0)
                  "Tienes $pendingCount vídeo(s) pendientes de confirmar como musicales."
                else "No hay vídeos en esta categoría",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center,
            )
            FilledTonalButton(
              onClick = {
                activeFilter =
                  if (activeFilter == VideoFilterOption.MUSIC && pendingCount > 0)
                    VideoFilterOption.PENDING
                  else VideoFilterOption.ALL
              },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(
                if (activeFilter == VideoFilterOption.MUSIC && pendingCount > 0)
                  "Revisar pendientes"
                else "Ver todos"
              )
            }
          }
        }
      }
    } else {
      items(
        items = filteredVideos,
        key = { it.uri },
      ) { video ->
        SavedVideoCard(
          video = video,
          onClick = { onPlayVideo(video) },
          onRemove = { onRemoveVideo(video.uri) },
          onManualClassify = { target -> onManualClassify(video.uri, target) },
        )
      }
    }
  }
}

@Composable
private fun VideosHeaderCard(
  totalCount: Int,
  pendingCount: Int,
  isInspectingVideo: Boolean,
  onAddVideos: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Rounded.VideoLibrary,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Vídeos musicales",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text =
              when {
                totalCount == 0 && pendingCount == 0 ->
                  "Solo vídeos musicales reconocidos • sin permisos extra"
                pendingCount > 0 ->
                  "$totalCount musicales • $pendingCount pendientes de revisar"
                else -> "$totalCount musicales conectados con Música"
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Button(
          onClick = onAddVideos,
          enabled = !isInspectingVideo,
          modifier = Modifier.heightIn(min = 48.dp).testTag("videos_header_add_btn"),
        ) {
          if (isInspectingVideo) {
            CircularProgressIndicator(
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Cargando…")
          } else {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Agregar vídeos")
          }
        }
      }
    }
  }
}

@Composable
private fun VideosEmptyState(
  isInspectingVideo: Boolean,
  onAddVideos: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("videos_empty_state"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
              Brush.linearGradient(
                colors =
                  listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.secondaryContainer,
                  )
              )
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Movie,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(32.dp),
        )
      }

      Text(
        text = "Tus vídeos musicales, listos en Sonora",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )

      Text(
        text =
          "Selecciona uno o varios vídeos desde el selector nativo de Android. Sonora los guarda aquí localmente sin pedir permisos extra ni subir nada.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(4.dp))

      Button(
        onClick = onAddVideos,
        enabled = !isInspectingVideo,
        modifier = Modifier.heightIn(min = 48.dp).testTag("videos_add_btn"),
      ) {
        if (isInspectingVideo) {
          CircularProgressIndicator(
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Analizando vídeos…")
        } else {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Agregar vídeos")
        }
      }
    }
  }
}

@Composable
private fun SavedVideoCard(
  video: MusicVideoItem,
  onClick: () -> Unit,
  onRemove: () -> Unit,
  onManualClassify: (VideoClassification) -> Unit,
) {
  val context = LocalContext.current
  val cachedBitmap = remember(video.uri) { VideoThumbnailCache.get(video.uri) }
  val thumbnail by produceState(initialValue = cachedBitmap, key1 = video.uri) {
    if (value != null) return@produceState
    val loaded = withContext(Dispatchers.IO) {
      loadVideoThumbnail(context.applicationContext, video.uri, video.durationMs)
    }
    if (loaded != null) {
      VideoThumbnailCache.put(video.uri, loaded)
      value = loaded
    }
  }

  val displayTitle = video.title.ifBlank { video.displayName }
  val displaySubtitle =
    buildString {
      if (video.artist.isNotBlank()) {
        append(video.artist)
      } else {
        append(video.displayName)
      }
      if (video.width > 0 && video.height > 0) {
        append(" • ${video.width}×${video.height}")
      }
    }

  val badgeLabel: String
  val badgeContainerColor: androidx.compose.ui.graphics.Color
  val badgeContentColor: androidx.compose.ui.graphics.Color
  val badgeIcon: androidx.compose.ui.graphics.vector.ImageVector
  when (video.classification) {
    VideoClassification.MUSIC_VIDEO -> {
      badgeLabel = if (video.isManualClassification) "Musical (manual)" else "Musical"
      badgeContainerColor = MaterialTheme.colorScheme.primaryContainer
      badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer
      badgeIcon = Icons.Rounded.AutoAwesome
    }
    VideoClassification.PENDING_CLASSIFICATION -> {
      badgeLabel = "Pendiente"
      badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer
      badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer
      badgeIcon = Icons.Rounded.HelpOutline
    }
    VideoClassification.NORMAL_VIDEO -> {
      badgeLabel = "No musical"
      badgeContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
      badgeContentColor = MaterialTheme.colorScheme.onSurfaceVariant
      badgeIcon = Icons.Rounded.Movie
    }
    VideoClassification.NO_AUDIO_VIDEO -> {
      badgeLabel = "Sin audio"
      badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer
      badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer
      badgeIcon = Icons.AutoMirrored.Rounded.VolumeOff
    }
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .semantics {
          contentDescription = "$displayTitle, $badgeLabel, reproducir vídeo"
        }
        .testTag("video_item_${video.stableId}"),
  ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // 16:9 Thumbnail
          Box(
            modifier =
              Modifier
                .width(112.dp)
                .height(63.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                  Brush.linearGradient(
                    colors =
                      listOf(
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                      )
                  )
                ),
            contentAlignment = Alignment.Center,
          ) {
            val bmp = thumbnail
            if (bmp != null && !bmp.isRecycled) {
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              Icon(
                imageVector =
                  if (video.classification == VideoClassification.MUSIC_VIDEO) Icons.Rounded.AutoAwesome
                  else Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(26.dp),
              )
            }

            Box(
              modifier =
                Modifier
                  .size(26.dp)
                  .clip(RoundedCornerShape(999.dp))
                  .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(16.dp),
              )
            }

            if (video.durationMs > 0L) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
              ) {
                Text(
                  text = formatDuration(video.durationMs),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.inverseOnSurface,
                  modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
              }
            }
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = displayTitle,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = displaySubtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeContainerColor,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = badgeContentColor,
                    modifier = Modifier.size(12.dp),
                  )
                  Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeContentColor,
                    maxLines = 1,
                  )
                }
              }
              if (video.accessStatus != VideoAccessStatus.AVAILABLE) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = MaterialTheme.colorScheme.errorContainer,
                  modifier = Modifier.testTag("video_access_warning_${video.stableId}"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.WarningAmber,
                      contentDescription = video.accessStatus.label,
                      tint = MaterialTheme.colorScheme.onErrorContainer,
                      modifier = Modifier.size(12.dp),
                    )
                    Text(
                      text = video.accessStatus.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }

          IconButton(
            onClick = onRemove,
            modifier = Modifier.testTag("video_remove_${video.stableId}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Quitar de Vídeos musicales (mantiene Música y archivo original)",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Manual classification / correction row
        if (video.isPendingClassification || video.isNonMusical || video.isRecognizedMusicVideo) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!video.isRecognizedMusicVideo) {
              TextButton(
                onClick = { onManualClassify(VideoClassification.MUSIC_VIDEO) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("video_mark_music_${video.stableId}"),
              ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Marcar musical")
              }
            }
            if (!video.isNonMusical) {
              TextButton(
                onClick = { onManualClassify(VideoClassification.NORMAL_VIDEO) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("video_mark_normal_${video.stableId}"),
              ) {
                Text(if (video.isPendingClassification) "No musical" else "Corregir a no musical")
              }
            }
          }
        }
      }
    }
  }
