package com.sonora.musiclocal.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.sonora.musiclocal.R

@Composable
fun AlbumArtwork(
  artworkUri: String?,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(12.dp),
) {
  val context = LocalContext.current
  val model =
    remember(context, artworkUri) {
      ImageRequest.Builder(context)
        .data(artworkUri?.takeIf { it.isNotBlank() })
        .crossfade(200)
        .placeholder(R.drawable.img_default_album)
        .error(R.drawable.img_default_album)
        .fallback(R.drawable.img_default_album)
        .build()
    }

  AsyncImage(
    model = model,
    contentDescription = contentDescription,
    contentScale = ContentScale.Crop,
    modifier =
      modifier
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
  )
}
