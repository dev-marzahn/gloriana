package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val CLOSING_SHARE = 0.5f
private const val MILLIS_PER_SECOND = 1_000f
private const val SPEED_WINDOW_MILLIS = 200L
private const val STOPPED_AFTER_MILLIS = 80L
private val FlingSpeedPerSecond = 125.dp

internal enum class SheetPosition { Open, Closed }

internal fun swipeCloses(closedFraction: Float, velocityTowardEdge: Float, flingVelocity: Float): Boolean = when {
  velocityTowardEdge >= flingVelocity -> true
  velocityTowardEdge <= -flingVelocity -> false
  else -> closedFraction >= CLOSING_SHARE
}

internal class FingerSpeed {
  private class Sample(val millis: Long, val x: Float)

  private val samples = ArrayDeque<Sample>()
  private var lastMovedMillis = 0L

  fun add(millis: Long, x: Float) {
    if (samples.lastOrNull()?.x != x) lastMovedMillis = millis
    samples.addLast(Sample(millis, x))
    while (samples.size > 2 && millis - samples[1].millis >= SPEED_WINDOW_MILLIS) samples.removeFirst()
  }

  fun perSecond(): Float {
    val first = samples.firstOrNull() ?: return 0f
    val last = samples.last()
    val millis = last.millis - first.millis
    val stopped = last.millis - lastMovedMillis > STOPPED_AFTER_MILLIS
    return if (millis > 0 && !stopped) (last.x - first.x) * MILLIS_PER_SECOND / millis else 0f
  }
}

@Stable
internal class SwipeToClose(
  private val position: AnchoredDraggableState<SheetPosition>,
  private val towardEdge: Float,
  private val flingVelocity: Float,
  private val closing: AnimationSpec<Float>,
  private val settling: AnimationSpec<Float>,
  private val scope: CoroutineScope,
) {
  private var settle: Job? = null

  val offset: Float get() = position.offset

  val closedFraction: Float get() = closedFraction(position)

  fun draggable(enabled: Boolean): Modifier =
    if (enabled) Modifier.pointerInput(this) { followSwipes(::drag, ::release) } else Modifier

  private fun drag(delta: Float) {
    settle?.cancel()
    position.dispatchRawDelta(delta)
  }

  private fun release(velocity: Float) {
    settle = scope.launch { settleOrClose(velocity) }
  }

  private suspend fun settleOrClose(velocity: Float) {
    val closes = swipeCloses(closedFraction, velocity * towardEdge, flingVelocity)
    val target = if (closes) SheetPosition.Closed else SheetPosition.Open
    position.anchoredDrag { anchors ->
      animate(position.offset, anchors.positionOf(target), velocity, if (closes) closing else settling) { value, _ ->
        dragTo(value)
      }
    }
  }
}

private suspend fun PointerInputScope.followSwipes(onDrag: (Float) -> Unit, onRelease: (velocity: Float) -> Unit) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val speed = FingerSpeed()
    speed.add(down)
    val start = awaitPastSlop(down, speed) ?: return@awaitEachGesture
    val travel = start.position.x - down.position.x
    onDrag(travel - sign(travel) * viewConfiguration.touchSlop)
    start.consume()
    val velocity = try {
      followToRelease(start, speed, onDrag)
    } catch (interrupted: CancellationException) {
      onRelease(0f)
      throw interrupted
    }
    onRelease(velocity)
  }
}

private suspend fun AwaitPointerEventScope.awaitPastSlop(
  down: PointerInputChange,
  speed: FingerSpeed,
): PointerInputChange? {
  fun PointerInputChange.pastSlop() = abs(position.x - down.position.x) > viewConfiguration.touchSlop
  var change: PointerInputChange
  do {
    change = awaitUnconsumedChange(down.id) ?: return null
    speed.add(change)
  } while (change.pressed && !change.pastSlop())
  return change.takeIf { it.pastSlop() }
}

private suspend fun AwaitPointerEventScope.followToRelease(
  start: PointerInputChange,
  speed: FingerSpeed,
  onDrag: (Float) -> Unit,
): Float {
  var change = start
  while (change.pressed) {
    change = awaitUnconsumedChange(start.id) ?: return 0f
    onDrag(change.positionChange().x)
    speed.add(change)
    change.consume()
  }
  return speed.perSecond()
}

private suspend fun AwaitPointerEventScope.awaitUnconsumedChange(pointer: PointerId): PointerInputChange? =
  awaitPointerEvent().changes.firstOrNull { it.id == pointer }?.takeUnless { it.isConsumed }

private fun FingerSpeed.add(change: PointerInputChange) = add(change.uptimeMillis, change.position.x)

private fun closedFraction(position: AnchoredDraggableState<SheetPosition>): Float {
  val closedAt = position.anchors.positionOf(SheetPosition.Closed)
  return (position.offset / closedAt).coerceIn(0f, 1f)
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
  val scope = rememberCoroutineScope()
  return remember(position, towardEdge, flingVelocity, closing, settling, scope) {
    SwipeToClose(position, towardEdge, flingVelocity, closing, settling, scope)
  }
}
