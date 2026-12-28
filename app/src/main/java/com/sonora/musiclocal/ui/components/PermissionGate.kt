package com.sonora.musiclocal.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sonora.musiclocal.R

fun hasAudioPermission(context: Context): Boolean {
  val audioPermission =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      Manifest.permission.READ_MEDIA_AUDIO
    } else {
      Manifest.permission.READ_EXTERNAL_STORAGE
    }
  return ContextCompat.checkSelfPermission(context, audioPermission) ==
    PackageManager.PERMISSION_GRANTED
}

fun requiredMediaPermissions(): Array<String> =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    arrayOf(
      Manifest.permission.READ_MEDIA_AUDIO,
      Manifest.permission.POST_NOTIFICATIONS,
    )
  } else {
    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
  }

@Composable
fun PermissionGate(
  onPermissionGranted: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var requestedOnce by remember { mutableStateOf(false) }

  val launcher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
      requestedOnce = true
      if (hasAudioPermission(context)) {
        onPermissionGranted()
      }
    }

  Column(
    modifier = modifier.fillMaxSize().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 460.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_default_album),
        contentDescription = "Arte de Sonora",
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(180.dp).clip(RoundedCornerShape(28.dp)),
      )

      Spacer(modifier = Modifier.height(28.dp))

      Text(
        text = stringResource(R.string.permission_title),
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = stringResource(R.string.permission_desc),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(28.dp))

      Button(
        onClick = { launcher.launch(requiredMediaPermissions()) },
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("grant_audio_permission_btn"),
      ) {
        Text(stringResource(R.string.permission_grant))
      }

      if (requestedOnce && !hasAudioPermission(context)) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = stringResource(R.string.permission_denied_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
          onClick = {
            val intent =
              Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
              )
            context.startActivity(intent)
          },
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Text(stringResource(R.string.open_settings))
        }
      }
    }
  }
}
