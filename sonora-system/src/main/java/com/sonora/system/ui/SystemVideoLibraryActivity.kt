package com.sonora.system.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemContract
import com.sonora.system.BuildConfig
import com.sonora.system.R
import com.sonora.system.data.SystemVideoDatabase
import com.sonora.system.data.SystemVideoEntity
import com.sonora.system.engine.SmartMusicLibrary
import com.sonora.system.engine.SystemVideoClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SystemDarkPalette =
  darkColorScheme(
    primary = Color(0xFF9C8CFF),
    secondary = Color(0xFF38BDF8),
    tertiary = Color(0xFFF472B6),
    background = Color(0xFF0D0E18),
    surface = Color(0xFF151728),
    surfaceContainer = Color(0xFF1B1E33),
  )

class SystemVideoLibraryActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val hostVerify =
      SonoraSignatureVerifier.verifyPackage(
        context = this,
        targetPackageName = SonoraSystemContract.SONORA_PACKAGE_NAME,
      )
    val dao = SystemVideoDatabase.get(this).videoDao()
    setContent {
      MaterialTheme(colorScheme = SystemDarkPalette) {
        if (!hostVerify.packageInstalled || !hostVerify.isSignatureValid) {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "Componente auxiliar de Sonora",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = "Sonora System depende funcionalmente de Sonora y no funciona como reproductor independiente. Instala o abre Sonora para acceder a la biblioteca de vídeos.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(16.dp))
              Button(onClick = { finish() }) { Text("Cerrar") }
            }
          }
          return@MaterialTheme
        }
        SystemVideoLibraryScreen(
          videosFlow = dao.observeAll(),
          onAddVideos = { uris, scope ->
            scope.launch {
              val entities =
                withContext(Dispatchers.IO) {
                  uris.map { uri ->
                    runCatching {
                      contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                      )
                    }
                    val inspected =
                      SystemVideoClassifier.inspectUri(this@SystemVideoLibraryActivity, uri)
                    SystemVideoEntity(
                      uri = inspected.uri,
                      displayName = inspected.displayName,
                      mimeType = inspected.mimeType,
                      durationMs = inspected.durationMs,
                      sizeBytes = inspected.sizeBytes,
                      classification = inspected.classification,
                      confidenceScore = inspected.confidenceScore,
                      isManualClassification = false,
                      reasonSummary = inspected.reasonSummary,
                      addedAtMs = System.currentTimeMillis(),
                    )
                  }
                }
              if (entities.isNotEmpty()) {
                withContext(Dispatchers.IO) { dao.upsertAll(entities) }
              }
            }
          },
          onPlayVideo = { video ->
            startActivity(
              Intent(this, SystemVideoPlayerActivity::class.java).apply {
                putExtra(SonoraSystemContract.EXTRA_VIDEO_URI, video.uri)
                putExtra(SonoraSystemContract.EXTRA_VIDEO_TITLE, video.displayName)
              }
            )
          },
          onToggleClassification = { video, scope ->
            val next =
              when (video.classification) {
                SystemVideoClassifier.CLASS_MUSIC_VIDEO -> SystemVideoClassifier.CLASS_OTHER_VIDEO
                else -> SystemVideoClassifier.CLASS_MUSIC_VIDEO
              }
            scope.launch(Dispatchers.IO) {
              dao.updateManualClassification(
                uri = video.uri,
                classification = next,
                reason = "Clasificado manualmente por el usuario",
              )
            }
          },
          onDeleteVideo = { video, scope ->
            scope.launch(Dispatchers.IO) { dao.deleteByUri(video.uri) }
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SystemVideoLibraryScreen(
  videosFlow: kotlinx.coroutines.flow.Flow<List<SystemVideoEntity>>,
  onAddVideos: (List<Uri>, kotlinx.coroutines.CoroutineScope) -> Unit,
  onPlayVideo: (SystemVideoEntity) -> Unit,
  onToggleClassification: (SystemVideoEntity, kotlinx.coroutines.CoroutineScope) -> Unit,
  onDeleteVideo: (SystemVideoEntity, kotlinx.coroutines.CoroutineScope) -> Unit,
) {
  val videos by videosFlow.collectAsStateWithLifecycle(initialValue = emptyList())
  val healthReport = remember(videos) { SmartMusicLibrary.analyzeLibrary(videos) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  val pickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      if (uris.isNotEmpty()) {
        onAddVideos(uris, scope)
      }
    }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.app_name),
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "v${BuildConfig.VERSION_NAME} · ${stringResource(R.string.video_library_subtitle)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          pickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
          )
        },
        modifier = Modifier.testTag("system_add_videos_fab"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_video_action))
      }
    },
  ) { innerPadding ->
    if (videos.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = stringResource(R.string.empty_videos_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.empty_videos_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(20.dp))
          Button(
            onClick = {
              pickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
              )
            },
            modifier = Modifier.testTag("system_empty_add_videos_btn"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.add_video_action))
          }
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = "Paquete: ${context.packageName}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item(key = "smart_library_health") {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().testTag("system_library_health_banner"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Biblioteca: ${healthReport.totalItems} vídeos",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text =
                  buildString {
                    append("${healthReport.duplicateCount} dup.")
                    if (healthReport.unreadableOrIncomplete.isNotEmpty()) {
                      append(" · ${healthReport.unreadableOrIncomplete.size} incompl.")
                    }
                  },
                style = MaterialTheme.typography.labelSmall,
                color =
                  if (healthReport.duplicateCount > 0 || healthReport.unreadableOrIncomplete.isNotEmpty()) {
                    MaterialTheme.colorScheme.tertiary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
              )
            }
          }
        }

        items(videos, key = { it.uri }) { video ->
          val badgeLabel =
            when (video.classification) {
              SystemVideoClassifier.CLASS_MUSIC_VIDEO -> "Videoclip"
              SystemVideoClassifier.CLASS_PROBABLE_MUSIC_VIDEO -> "Probable musical"
              else -> "Otro vídeo"
            }
          val smartTags = remember(video.uri, video.classification, video.durationMs, video.isManualClassification) {
            SmartMusicLibrary.generateVideoTags(video)
          }
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable { onPlayVideo(video) }
                .testTag("system_video_card"),
          ) {
            Column(modifier = Modifier.padding(14.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                  modifier = Modifier.size(44.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Rounded.PlayArrow,
                      contentDescription = "Reproducir vídeo",
                      tint = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = video.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = video.reasonSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(onClick = { onDeleteVideo(video, scope) }) {
                  Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Quitar de la biblioteca",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Spacer(modifier = Modifier.height(8.dp))
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                AssistChip(
                  onClick = { onToggleClassification(video, scope) },
                  label = { Text(badgeLabel) },
                )
                Text(
                  text = "${video.durationMs / 1000}s · ${Math.round(video.confidenceScore * 100)}%",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.align(Alignment.CenterVertically),
                )
                smartTags.take(2).forEach { tag ->
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                    modifier = Modifier.align(Alignment.CenterVertically),
                  ) {
                    Text(
                      text = tag,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.secondary,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
