package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_full_screen
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.ic_close_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2f
private const val SWIPE_TO_CLOSE_PX = 120f
private val CloseSize = 48.dp
internal const val AVATAR_VIEWER_IMAGE_TAG = "avatar viewer image"

@Composable
fun Modifier.opensFullScreenAvatar(
  name: String,
  shape: Shape,
  onAvatar: () -> Unit,
): Modifier {
  val label = stringResource(Res.string.avatar_full_screen, name)
  return tappable(shape, Role.Image, label, onClick = onAvatar).clip(shape)
}

@Composable
internal fun Modifier.avatarFrame(
  shown: ImageLoad,
  name: String,
  shape: Shape,
  onOpenFullScreen: (() -> Unit)?,
): Modifier = if (onOpenFullScreen != null && shown is ImageLoad.Ready) {
  opensFullScreenAvatar(name, shape, onOpenFullScreen)
} else {
  clip(shape)
}

@Composable
fun FullScreenAvatar(name: String, avatarPath: String, onClose: () -> Unit) {
  FullScreenAvatarDialog(onClose) {
    Viewer(name, avatarPath, bitmap = null, onClose = onClose)
  }
}

@Composable
fun FullScreenAvatar(name: String, bitmap: ImageBitmap, onClose: () -> Unit) {
  FullScreenAvatarDialog(onClose) {
    Viewer(name, avatarPath = null, bitmap = bitmap, onClose = onClose)
  }
}

@Composable
private fun FullScreenAvatarDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
  Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
    ImmersiveDialogWindow()
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val fade = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.fade { slow }
    AnimatedVisibility(shown, enter = fadeIn(fade), exit = fadeOut(fade)) {
      content()
    }
  }
}

@Stable
private class ViewerTransform(private val scope: CoroutineScope) {
  var zoom by mutableFloatStateOf(1f)
    private set
  var pan by mutableStateOf(Offset.Zero)
    private set
  var dragged by mutableFloatStateOf(0f)
    private set
  private var zoomVelocity = 0f
  private var dragVelocity = 0f
  private var settling: Job? = null

  fun follow(panChange: Offset, zoomChange: Float) {
    stopSettling()
    zoomVelocity = 0f
    dragged = 0f
    zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM)
    pan = if (zoom > 1f) pan + panChange else Offset.Zero
  }

  fun drag(amount: Float) {
    stopSettling()
    dragVelocity = 0f
    dragged = (dragged + amount).coerceAtLeast(0f)
  }

  fun settleZoom(target: Float, spec: AnimationSpec<Float>) = settle {
    val fromZoom = zoom
    val fromPan = pan
    val fromDragged = dragged
    val distance = target - fromZoom
    animate(fromZoom, target, zoomVelocity, spec) { value, velocity ->
      zoomVelocity = velocity
      zoom = value.coerceIn(1f, MAX_ZOOM)
      val left = if (distance == 0f) 0f else ((target - value) / distance).coerceIn(0f, 1f)
      pan = fromPan * left
      dragged = fromDragged * left
    }
  }

  fun settleDrag(spec: AnimationSpec<Float>) = settle {
    animate(dragged, 0f, dragVelocity, spec) { value, velocity ->
      dragVelocity = velocity
      dragged = value.coerceAtLeast(0f)
    }
  }

  private fun settle(animation: suspend () -> Unit) {
    stopSettling()
    settling = scope.launch { animation() }
  }

  private fun stopSettling() {
    settling?.cancel()
    settling = null
  }
}

@Composable
private fun Viewer(name: String, avatarPath: String?, bitmap: ImageBitmap?, onClose: () -> Unit) {
  val colors = GlorianaTheme.colors
  val scope = rememberCoroutineScope()
  val transform = remember(scope) { ViewerTransform(scope) }
  val atRest by remember(transform) { derivedStateOf { transform.zoom == 1f } }
  val settle: AnimationSpec<Float> =
    if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.spatial.slow.spec()
  BoxWithConstraints(
    Modifier
      .fillMaxSize()
      .background(colors.pictureShade.copy(alpha = 1f))
      .onKeyEvent { event -> (event.key == Key.Escape).also { if (it) onClose() } },
  ) {
    val maxSidePx = with(LocalDensity.current) { maxOf(maxWidth, maxHeight).roundToPx() * 2 }
    val image by rememberImageFile(avatarPath, maxSidePx)
    val shownBitmap = bitmap ?: (image as? ImageLoad.Ready)?.bitmap
    shownBitmap?.let { shown ->
      Image(
        shown,
        null,
        Modifier
          .testTag(AVATAR_VIEWER_IMAGE_TAG)
          .fillMaxSize()
          .pointerInput(transform) {
            detectTransformGestures { _, panChange, zoomChange, _ -> transform.follow(panChange, zoomChange) }
          }
          .pointerInput(transform, settle) {
            detectTapGestures(onDoubleTap = {
              transform.settleZoom(if (transform.zoom > 1f) 1f else DOUBLE_TAP_ZOOM, settle)
            })
          }
          .pointerInput(transform, settle, atRest) {
            if (atRest) {
              detectVerticalDragGestures(
                onDragEnd = { if (transform.dragged > SWIPE_TO_CLOSE_PX) onClose() else transform.settleDrag(settle) },
                onVerticalDrag = { _, amount -> transform.drag(amount) },
              )
            }
          }
          .graphicsLayer {
            scaleX = transform.zoom
            scaleY = transform.zoom
            translationX = transform.pan.x
            translationY = transform.pan.y + transform.dragged
          },
        contentScale = ContentScale.Fit,
      )
    }
    TopBar(name, onClose, Modifier.align(Alignment.TopStart))
  }
}

@Composable
private fun TopBar(name: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val onImage = colors.onAvatar
  Row(
    modifier
      .fillMaxWidth()
      .background(colors.pictureShade)
      .windowInsetsPadding(ShellInsets.safeArea)
      .heightIn(min = CloseSize)
      .padding(horizontal = GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val shape = GlorianaTheme.shapes.control
    Box(Modifier.size(CloseSize).tappable(shape, onClick = onClose), contentAlignment = Alignment.Center) {
      Icon(painterResource(Res.drawable.ic_close_20), stringResource(Res.string.close), tint = onImage)
    }
    Text(name, style = GlorianaTheme.type.material.titleMedium, color = onImage, maxLines = 1)
  }
}

@Composable
internal expect fun ImmersiveDialogWindow()
