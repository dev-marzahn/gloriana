package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.first

private const val CLOSING_SHARE = 0.5f
private val FlingSpeedPerSecond = 125.dp

internal enum class SheetPosition { Open, Closed }

internal fun swipeCloses(closedFraction: Float, velocityTowardEdge: Float, flingVelocity: Float): Boolean = when {
  velocityTowardEdge >= flingVelocity -> true
  velocityTowardEdge <= -flingVelocity -> false
  else -> closedFraction >= CLOSING_SHARE
}

@Stable
internal class SwipeToClose(
  private val position: AnchoredDraggableState<SheetPosition>,
  private val fling: FlingBehavior,
) {
  val offset: Float get() = position.offset

  val closedFraction: Float get() = closedFraction(position)

  fun draggable(enabled: Boolean): Modifier = Modifier.anchoredDraggable(
    position,
    reverseDirection = false,
    orientation = Orientation.Horizontal,
    enabled = enabled,
    flingBehavior = fling,
  )
}

private fun closedFraction(position: AnchoredDraggableState<SheetPosition>): Float {
  val closedAt = position.anchors.positionOf(SheetPosition.Closed)
  return (position.offset / closedAt).coerceIn(0f, 1f)
}

private class SettleOrClose(
  private val position: AnchoredDraggableState<SheetPosition>,
  private val towardEdge: Float,
  private val flingVelocity: Float,
  private val closing: AnimationSpec<Float>,
  private val settling: AnimationSpec<Float>,
) : FlingBehavior {
  override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
    val closes = swipeCloses(closedFraction(position), initialVelocity * towardEdge, flingVelocity)
    val target = position.anchors.positionOf(if (closes) SheetPosition.Closed else SheetPosition.Open)
    var reached = position.offset
    animate(reached, target, initialVelocity, if (closes) closing else settling) { value, _ ->
      scrollBy(value - reached)
      reached = value
    }
    return 0f
  }
}

@Composable
internal fun rememberSwipeToClose(width: Dp, towardEdge: Float, open: Boolean, onClose: () -> Unit): SwipeToClose {
  val motion = GlorianaTheme.motion
  val density = LocalDensity.current
  val widthPx = with(density) { width.toPx() }
  val flingVelocity = with(density) { FlingSpeedPerSecond.toPx() }
  val position = remember(widthPx, towardEdge) {
    AnchoredDraggableState(
      SheetPosition.Open,
      DraggableAnchors {
        SheetPosition.Open at 0f
        SheetPosition.Closed at towardEdge * widthPx
      },
    )
  }
  val close by rememberUpdatedState(onClose)
  LaunchedEffect(position, open) {
    if (!open) return@LaunchedEffect
    if (position.settledValue == SheetPosition.Closed) position.snapTo(SheetPosition.Open)
    snapshotFlow { position.settledValue }.first { it == SheetPosition.Closed }
    close()
  }
  val closing = motion.exit.tween<Float>()
  val settling = motion.standard.tween<Float>()
  return remember(position, flingVelocity, closing, settling) {
    SwipeToClose(position, SettleOrClose(position, towardEdge, flingVelocity, closing, settling))
  }
}
