package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.approachLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.lerp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.HeaderTile
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.rowHeight
import dev.marzahn.gloriana.ui.components.tileSize
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion
import kotlin.uuid.Uuid

private const val CONTAINER_ROW_Z_INDEX = 0f
private const val CONTAINER_PAGE_Z_INDEX = 1f
private const val SHARED_ELEMENT_Z_INDEX = 2f

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal enum class SharedItemKind(val prefix: String) {
  Chat("chat"),
  Persona("persona"),
  Preset("preset"),
  Lorebook("lorebook"),
  RegexSet("regex-set"),
  Connection("connection"),
}

@Immutable
internal data class SharedItem(val kind: SharedItemKind, val id: Uuid) {
  val containerKey: String get() = "${kind.prefix}/$id/container"
  val pictureKey: String get() = "${kind.prefix}/$id/picture"
  val nameKey: String get() = "${kind.prefix}/$id/name"

  companion object {
    fun chat(id: Uuid) = SharedItem(SharedItemKind.Chat, id)
    fun persona(id: Uuid) = SharedItem(SharedItemKind.Persona, id)
    fun preset(id: Uuid) = SharedItem(SharedItemKind.Preset, id)
    fun lorebook(id: Uuid) = SharedItem(SharedItemKind.Lorebook, id)
    fun regexSet(id: Uuid) = SharedItem(SharedItemKind.RegexSet, id)
    fun connection(id: Uuid) = SharedItem(SharedItemKind.Connection, id)
  }
}

interface SharedContainerRoute : NavKey {
  val sharedContainerKey: String
}

@Immutable
internal data class ContainerCornerShape(
  val rowHeight: Dp,
  val pageHeightPx: Float,
  val rowRadius: Dp,
) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val rowHeightPx = with(density) { rowHeight.toPx() }
    val fraction = if (pageHeightPx <= rowHeightPx) {
      1f
    } else {
      ((size.height - rowHeightPx) / (pageHeightPx - rowHeightPx)).coerceIn(0f, 1f)
    }
    val radiusPx = with(density) { rowRadius.toPx() } * (1f - fraction)
    return if (radiusPx <= 0f) {
      Outline.Rectangle(size.toRect())
    } else {
      Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radiusPx)))
    }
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
  SharedItemKind.Preset, SharedItemKind.Lorebook, SharedItemKind.RegexSet, SharedItemKind.Connection -> tileMorphShape()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedContainerRow(item: SharedItem?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || item == null) return this
  return containerBounds(
    scope = scope,
    containerKey = item.containerKey,
    enter = EnterTransition.None,
    exit = ExitTransition.None,
    zIndex = CONTAINER_ROW_Z_INDEX,
  )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedContainerPage(containerKey: String?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || containerKey == null) return this
  val motion = GlorianaTheme.motion
  return containerBounds(
    scope = scope,
    containerKey = containerKey,
    enter = fadeIn(motion.fade { slow }),
    exit = fadeOut(motion.fade { slow }),
    zIndex = CONTAINER_PAGE_Z_INDEX,
  )
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedContainerPageContent(containerKey: String?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || containerKey == null) return this
  return approachLayout(
    isMeasurementApproachInProgress = { scope.isTransitionActive },
  ) { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(lookaheadSize.width, lookaheadSize.height))
    layout(
      constraints.constrainWidth(lookaheadSize.width),
      constraints.constrainHeight(lookaheadSize.height),
    ) {
      placeable.place(0, 0)
    }
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun rememberBoundsTransform(spec: LookMotion.(settle: Rect) -> FiniteAnimationSpec<Rect>): BoundsTransform {
  val motion = GlorianaTheme.motion
  val density = LocalDensity.current
  return remember(motion, density) {
    val settle = motion.boundsSettleThreshold(density)
    BoundsTransform { _, _ -> motion.spec(settle) }
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.containerBounds(
  scope: SharedTransitionScope,
  containerKey: String,
  enter: EnterTransition,
  exit: ExitTransition,
  zIndex: Float,
): Modifier {
  val animatedVisibilityScope = LocalNavAnimatedContentScope.current
  val pageHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
  val rowRadius = GlorianaTheme.shapes.controlRadius
  val boundsTransform = rememberBoundsTransform { settle -> spatial.slow.specWithoutOvershoot(settle) }
  val clipShape = remember(pageHeightPx, rowRadius) {
    ContainerCornerShape(ListDensity.Screen.rowHeight, pageHeightPx, rowRadius)
  }
  return with(scope) {
    sharedBounds(
      sharedContentState = rememberSharedContentState(key = containerKey),
      animatedVisibilityScope = animatedVisibilityScope,
      enter = enter,
      exit = exit,
      boundsTransform = boundsTransform,
      resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
      zIndexInOverlay = zIndex,
      clipInOverlayDuringTransition = OverlayClip(clipShape),
    )
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedPicture(item: SharedItem?): Modifier {
  val scope = LocalSharedTransitionScope.current
  if (scope == null || item == null) return this
  val animatedVisibilityScope = LocalNavAnimatedContentScope.current
  val boundsTransform = rememberBoundsTransform { settle -> spatial.fast.spec(settle) }
  val clipShape = item.kind.clipShape()
  return with(scope) {
    sharedElement(
      sharedContentState = rememberSharedContentState(key = item.pictureKey),
      animatedVisibilityScope = animatedVisibilityScope,
      boundsTransform = boundsTransform,
      zIndexInOverlay = SHARED_ELEMENT_Z_INDEX,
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
  val boundsTransform = rememberBoundsTransform { settle -> spatial.default.spec(settle) }
  return with(scope) {
    sharedBounds(
      sharedContentState = rememberSharedContentState(key = item.nameKey),
      animatedVisibilityScope = animatedVisibilityScope,
      enter = fadeIn(motion.fade { fast }),
      exit = fadeOut(motion.fade { fast }),
      boundsTransform = boundsTransform,
      resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
      zIndexInOverlay = SHARED_ELEMENT_Z_INDEX,
    )
  }
}
