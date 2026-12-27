package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_drag_indicator
import dev.marzahn.gloriana.ui.resources.move_down
import dev.marzahn.gloriana.ui.resources.move_up
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.focusRing
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.hypot

private val TouchHandle = 48.dp
private val PointerHandleWidth = 32.dp
private val HandleIcon = 20.dp
internal val reorderHandleWidth: Dp
  @Composable @ReadOnlyComposable
  get() = if (GlorianaTheme.widthClass.pointerDense) PointerHandleWidth else TouchHandle

internal val ScrollEdge = 56.dp
internal val FastestScrollPerSecond = 1200.dp

internal class ReorderNews(val text: String, val serial: Int)

internal sealed interface RowHit<K> {
  val key: K

  class Handle<K>(override val key: K) : RowHit<K>

  class Body<K>(override val key: K) : RowHit<K>
}

private sealed interface PickUp {
  class FromHandle(val initialY: Float) : PickUp

  data object AfterLongPress : PickUp
}

private class SlopReached(val change: PointerInputChange, val deltaY: Float)

internal interface RowMoves<K> {
  val lift: RowLift<K>
  val arranged: List<K>
  val enabled: Boolean get() = true

  fun name(key: K): String

  fun move(key: K, step: Step)

  fun drop()
}

internal val <K> RowMoves<K>.shown: List<K> get() = lift.shown(arranged)

internal fun <K> RowMoves<K>.steps(key: K): List<Step> =
  if (enabled) Step.entries.filter { arranged.stepped(key, it) != null } else emptyList()

internal fun <K> RowMoves<K>.handleKey(key: K, pressed: Key): Boolean {
  val liftedHere = lift.lifted == key
  return enabled && when (pressed) {
    Key.Spacebar, Key.Enter, Key.NumPadEnter -> {
      if (liftedHere) drop() else lift.lift(key, arranged, withKeys = true)
      true
    }
    Key.DirectionUp -> liftedHere.also { if (it) lift.step(Step.Up) }
    Key.DirectionDown -> liftedHere.also { if (it) lift.step(Step.Down) }
    Key.Escape -> liftedHere.also { if (it) lift.putBack() }
    else -> false
  }
}

@Composable
internal fun <K> ScrollWhileDragging(lift: RowLift<K>) {
  val density = LocalDensity.current
  LaunchedEffect(lift, lift.dragging) {
    if (lift.dragging) with(density) { lift.scrollWhileDragging(ScrollEdge.toPx(), FastestScrollPerSecond.toPx()) }
  }
}

@Composable
internal fun <K> moveActions(rows: RowMoves<K>, key: K): List<CustomAccessibilityAction> {
  val labels = mapOf(Step.Up to stringResource(Res.string.move_up), Step.Down to stringResource(Res.string.move_down))
  return rows.steps(key).map { step ->
    CustomAccessibilityAction(labels.getValue(step)) {
      rows.move(key, step)
      true
    }
  }
}

@Composable
internal fun <K> ReorderHandle(rows: RowMoves<K>, key: K, modifier: Modifier = Modifier) {
  val current by rememberUpdatedState(rows)
  ReorderCue(
    rows,
    key,
    modifier.pointerInput(key, rows.enabled) { if (current.enabled) dragRow({ current }, key) },
  )
}

@Composable
internal fun <K> ReorderCue(rows: RowMoves<K>, key: K, modifier: Modifier = Modifier) {
  val current by rememberUpdatedState(rows)
  val interaction = remember { MutableInteractionSource() }
  val bringIntoView = remember { BringIntoViewRequester() }
  val liftedByKeys = rows.lift.lifted == key && rows.lift.byKeys
  LaunchedEffect(liftedByKeys, rows.shown.indexOf(key)) { if (liftedByKeys) bringIntoView.bringIntoView() }
  val label = stringResource(Res.string.reorder_move_row, rows.name(key))
  val actions = moveActions(rows, key)
  val pointer = if (rows.enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier
  Box(
    modifier
      .then(pointer)
      .size(reorderHandleWidth, TouchHandle)
      .bringIntoViewRequester(bringIntoView)
      .focusRing(interaction, GlorianaTheme.shapes.control)
      .onPreviewKeyEvent { event -> event.type == KeyEventType.KeyDown && current.handleKey(key, event.key) }
      .focusable(rows.enabled, interaction)
      .semantics {
        contentDescription = label
        role = Role.Button
        customActions = actions
      },
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painterResource(Res.drawable.ic_drag_indicator),
      null,
      Modifier.size(HandleIcon),
      tint = GlorianaTheme.colors.textSubtle,
    )
  }
}

internal suspend fun <K> PointerInputScope.dragRowInList(
  rows: () -> RowMoves<K>,
  hitAt: (PointerId, Offset) -> RowHit<K>?,
  onLongPressLift: () -> Unit = {},
) = awaitEachGesture {
  val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
  val current = rows()
  val hit = if (current.enabled) hitAt(down.id, down.position) else null
  val pickUp = hit?.let { awaitPickUp(down.id, it) }
  if (hit != null && pickUp != null) {
    val now = rows()
    if (now.enabled) {
      now.lift.lift(hit.key, now.arranged, withKeys = false)
      when (pickUp) {
        is PickUp.FromHandle -> now.lift.drag(pickUp.initialY)
        PickUp.AfterLongPress -> onLongPressLift()
      }
      followDraggedPointer(down.id, hit.key, rows)
    }
  }
}

private suspend fun <K> AwaitPointerEventScope.awaitPickUp(pointerId: PointerId, hit: RowHit<K>): PickUp? =
  when (hit) {
    is RowHit.Handle -> awaitSlop(pointerId, viewConfiguration.touchSlop)?.let {
      it.change.consume()
      PickUp.FromHandle(it.deltaY)
    }
    is RowHit.Body -> {
      val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        awaitSlop(pointerId, viewConfiguration.touchSlop)
        Unit
      } == null
      if (timedOut) PickUp.AfterLongPress else null
    }
  }

private suspend fun AwaitPointerEventScope.awaitSlop(pointerId: PointerId, slop: Float): SlopReached? {
  var overX = 0f
  var overY = 0f
  var hit: SlopReached? = null
  var waiting = true
  while (waiting) {
    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointerId }
    if (change == null || !change.pressed || change.changedToUpIgnoreConsumed()) {
      waiting = false
    } else {
      val delta = change.positionChange()
      overX += delta.x
      overY += delta.y
      if (hypot(overX, overY) >= slop) {
        hit = SlopReached(change, overY)
        waiting = false
      }
    }
  }
  return hit
}

private suspend fun <K> AwaitPointerEventScope.followDraggedPointer(
  pointerId: PointerId,
  key: K,
  rows: () -> RowMoves<K>,
) {
  var tracking = true
  while (tracking) {
    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointerId }
    val delta = change?.positionChange()
    when {
      change == null -> {
        rows().lift.putBack()
        tracking = false
      }
      change.changedToUpIgnoreConsumed() -> {
        if (delta != null && delta.y != 0f && rows().lift.lifted == key) rows().lift.drag(delta.y)
        rows().drop()
        tracking = false
      }
      !change.pressed -> {
        rows().lift.putBack()
        tracking = false
      }
      else -> {
        change.consume()
        if (delta != null && delta.y != 0f && rows().lift.lifted == key) rows().lift.drag(delta.y)
      }
    }
  }
}

private suspend fun <K> PointerInputScope.dragRow(rows: () -> RowMoves<K>, key: K) =
  detectDragGestures(
    onDragStart = { rows().lift.lift(key, rows().arranged, withKeys = false) },
    onDrag = { change, amount ->
      change.consume()
      rows().lift.drag(amount.y)
    },
    onDragEnd = { rows().drop() },
    onDragCancel = { rows().lift.putBack() },
  )
