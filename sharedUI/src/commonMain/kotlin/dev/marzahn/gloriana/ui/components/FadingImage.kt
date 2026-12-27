package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.uuid.Uuid

@Composable
internal fun rememberShownImage(id: Uuid, path: String?, maxSide: Dp): ImageLoad {
  val maxSidePx = with(LocalDensity.current) { maxSide.roundToPx() }
  return rememberShownImage(id, rememberImageFile(path, maxSidePx).value)
}

@Composable
internal fun rememberShownImage(id: Uuid, load: ImageLoad): ImageLoad {
  var shown by remember(id) { mutableStateOf(load) }
  SideEffect(load) { if (load != ImageLoad.Loading) shown = load }
  return shown
}

@Composable
internal fun FadingImage(
  shown: ImageLoad,
  standIn: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  image: @Composable (ImageBitmap) -> Unit,
) {
  val fadeIn = fadeIn(GlorianaTheme.motion.fade { fast })
  AnimatedContent(
    shown,
    modifier,
    transitionSpec = { fadeIn togetherWith ExitTransition.KeepUntilTransitionsFinished using null },
    label = "image",
  ) { current ->
    when (current) {
      is ImageLoad.Ready -> image(current.bitmap)
      ImageLoad.Loading -> Box(Modifier.fillMaxSize().background(GlorianaTheme.colors.surface2))
      ImageLoad.Missing -> standIn()
    }
  }
}
