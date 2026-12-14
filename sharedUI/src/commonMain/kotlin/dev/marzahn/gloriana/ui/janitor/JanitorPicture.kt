package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import dev.marzahn.gloriana.ui.characters.LetterPicture
import dev.marzahn.gloriana.ui.components.ImageLoad
import dev.marzahn.gloriana.ui.components.avatarGradient
import dev.marzahn.gloriana.ui.components.rememberRemoteImage
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

private const val FACES_ALIGNMENT = -1f / 3f
private val TopThird = BiasAlignment(horizontalBias = 0f, verticalBias = FACES_ALIGNMENT)

@Composable
internal fun JanitorPicture(
  cardId: String,
  name: String,
  avatarUrl: String?,
  fetchAvatar: suspend (String) -> ByteArray?,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier) {
    val maxSidePx = with(LocalDensity.current) { maxOf(maxWidth, maxHeight).roundToPx().coerceAtLeast(1) }
    val load by rememberRemoteImage(avatarUrl, maxSidePx, fetchAvatar)
    JanitorPictureFrame(cardId, name, load, Modifier.fillMaxSize())
  }
}

@Composable
internal fun JanitorPictureFrame(
  cardId: String,
  name: String,
  load: ImageLoad,
  modifier: Modifier = Modifier,
) {
  when (load) {
    is ImageLoad.Ready -> Image(
      load.bitmap,
      null,
      modifier,
      alignment = TopThird,
      contentScale = ContentScale.Crop,
    )
    ImageLoad.Loading -> Box(modifier.background(GlorianaTheme.colors.surface2))
    ImageLoad.Missing -> LetterPicture(avatarGradient(cardId.hashCode()), name, modifier)
  }
}
