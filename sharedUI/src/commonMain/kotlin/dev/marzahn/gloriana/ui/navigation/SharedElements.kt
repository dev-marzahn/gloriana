package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.HeaderTile
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.tileSize
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.uuid.Uuid

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal enum class SharedItemKind(val prefix: String) {
  Chat("chat"),
  Persona("persona"),
  Preset("preset"),
  Lorebook("lorebook"),
  Connection("connection"),
}

@Immutable
internal data class SharedItem(val kind: SharedItemKind, val id: Uuid) {
  val pictureKey: String get() = "${kind.prefix}/$id/picture"
  val nameKey: String get() = "${kind.prefix}/$id/name"

  companion object {
    fun chat(id: Uuid) = SharedItem(SharedItemKind.Chat, id)
    fun persona(id: Uuid) = SharedItem(SharedItemKind.Persona, id)
    fun preset(id: Uuid) = SharedItem(SharedItemKind.Preset, id)
    fun lorebook(id: Uuid) = SharedItem(SharedItemKind.Lorebook, id)
    fun connection(id: Uuid) = SharedItem(SharedItemKind.Connection, id)
  }
}

@Immutable
internal data class MorphingRoundedShape(
  val startSide: Dp,
  val startRadius: Dp,
  val endSide: Dp,
  val endRadius: Dp,
) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val side = minOf(size.width, size.height)
    val startPx = with(density) { startSide.toPx() }
    val endPx = with(density) { endSide.toPx() }
    val fraction = if (endPx == startPx) 1f else ((side - startPx) / (endPx - startPx)).coerceIn(0f, 1f)
    val radiusPx = with(density) { lerp(startRadius, endRadius, fraction).toPx() }
    return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radiusPx)))
  }
}

@Composable
internal fun personaMorphShape(): Shape {
  val endRadius = GlorianaTheme.shapes.panelRadius
  return remember(endRadius) {
    MorphingRoundedShape(AvatarSize.List.side, AvatarSize.List.side / 2, AvatarSize.Header.side, endRadius)
  }
}

@Composable
internal fun tileMorphShape(): Shape {
  val startRadius = GlorianaTheme.shapes.controlRadius
  val endRadius = GlorianaTheme.shapes.panelRadius
  return remember(startRadius, endRadius) {
    MorphingRoundedShape(ListDensity.Screen.tileSize, startRadius, HeaderTile, endRadius)
  }
}

@Composable
private fun SharedItemKind.clipShape(): Shape = when (this) {
  SharedItemKind.Chat -> GlorianaTheme.shapes.pill
  SharedItemKind.Persona -> personaMorphShape()
  SharedItemKind.Preset, SharedItemKind.Lorebook, SharedItemKind.Connection -> tileMorphShape()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedPicture(item: SharedItem?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || item == null) return this
  val animatedVisibilityScope = LocalNavAnimatedContentScope.current
  val boundsTransform = rememberSharedBoundsTransform()
  val clipShape = item.kind.clipShape()
  return with(scope) {
    sharedElement(
      sharedContentState = rememberSharedContentState(key = item.pictureKey),
      animatedVisibilityScope = animatedVisibilityScope,
      boundsTransform = boundsTransform,
      clipInOverlayDuringTransition = OverlayClip(clipShape),
    )
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedName(item: SharedItem?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || item == null) return this
  val animatedVisibilityScope = LocalNavAnimatedContentScope.current
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val boundsTransform = rememberSharedBoundsTransform()
  val enter = if (reducedMotion) EnterTransition.None else fadeIn(motion.navigate.tween())
  val exit = if (reducedMotion) ExitTransition.None else fadeOut(motion.navigate.tween())
  return with(scope) {
    sharedBounds(
      sharedContentState = rememberSharedContentState(key = item.nameKey),
      animatedVisibilityScope = animatedVisibilityScope,
      enter = enter,
      exit = exit,
      boundsTransform = boundsTransform,
      resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
    )
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun rememberSharedBoundsTransform(): BoundsTransform {
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  return remember(motion, reducedMotion) {
    BoundsTransform { _, _ -> if (reducedMotion) snap() else motion.navigate.tween() }
  }
}
