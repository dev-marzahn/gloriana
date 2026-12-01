package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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

private val TouchHandle = 48.dp
private val PointerHandleWidth = 32.dp
private val HandleIcon = 20.dp
private val ScrollEdge = 64.dp
private val FastestScroll = 24.dp

internal class ReorderNews(val text: String, val serial: Int)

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
    if (lift.dragging) with(density) { lift.scrollWhileDragging(ScrollEdge.toPx(), FastestScroll.toPx()) }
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
  val interaction = remember { MutableInteractionSource() }
  val bringIntoView = remember { BringIntoViewRequester() }
  val liftedByKeys = rows.lift.lifted == key && rows.lift.byKeys
  LaunchedEffect(liftedByKeys, rows.shown.indexOf(key)) { if (liftedByKeys) bringIntoView.bringIntoView() }
  val label = stringResource(Res.string.reorder_move_row, rows.name(key))
  val actions = moveActions(rows, key)
  val width = if (GlorianaTheme.widthClass.pointerDense) PointerHandleWidth else TouchHandle
  Box(
    modifier
      .size(width, TouchHandle)
      .bringIntoViewRequester(bringIntoView)
      .focusRing(interaction, GlorianaTheme.shapes.control)
      .onPreviewKeyEvent { event -> event.type == KeyEventType.KeyDown && current.handleKey(key, event.key) }
      .focusable(rows.enabled, interaction)
      .pointerInput(key, rows.enabled) { if (current.enabled) dragRow({ current }, key) }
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
