package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.navigation.ReorderControl
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.uuid.Uuid

private const val FEWEST_ROWS_TO_REORDER = 2

private const val NOT_MOVED_KEY = "not-moved"

@Stable
class ReorderableList internal constructor(
  private val mode: ReorderMode,
  internal val moves: UserOrderMoves<*>,
  listState: LazyListState,
  internal val places: LazyRowPlaces,
  internal val handles: RowHandles<Uuid>,
  internal val lift: RowLift<Uuid>,
  internal val keyOf: (Uuid) -> Any,
  notMoved: State<NotMoved?>,
  saved: State<SavedMove?>,
) : KeyedList(listState) {
  val active: Boolean get() = mode.active

  internal val notMoved: NotMoved? by notMoved

  internal val saved: SavedMove? by saved

  fun control(kind: String, rowCount: Int): ReorderControl? =
    ReorderControl(kind, active, mode::start, mode::end, listState)
      .takeIf { rowCount >= if (active) 1 else FEWEST_ROWS_TO_REORDER }

  fun keyHints(hasItems: Boolean): KeyHints? = when {
    !hasItems -> null
    lift.lifted != null && lift.byKeys -> KeyHints.Lifted
    active -> KeyHints.Reorder
    else -> KeyHints.Browse
  }

  internal fun back() = if (lift.lifted == null) mode.end() else lift.putBack()

  internal fun rowsListed(count: Int) {
    if (count == 0) mode.end()
  }
}

@Composable
fun rememberReorderableList(
  moves: UserOrderMoves<*>,
  listState: LazyListState = rememberLazyListState(),
  keyOf: (Uuid) -> Any,
): ReorderableList {
  val mode = rememberReorderMode()
  val scope = rememberCoroutineScope()
  val currentKeyOf by rememberUpdatedState(keyOf)
  val notMoved = moves.notMoved.collectAsStateWithLifecycle()
  val saved = moves.saved.collectAsStateWithLifecycle()
  LaunchedEffect(moves, mode.active) { if (!mode.active) moves.dismiss() }
  DisposableEffect(moves) { onDispose { moves.dismiss() } }
  val list = remember(mode, moves, listState, scope, notMoved, saved) {
    val keyOfRow: (Uuid) -> Any = { currentKeyOf(it) }
    val places = LazyRowPlaces(listState, keyOfRow)
    val handles = RowHandles<Uuid>()
    val lift = RowLift(places, scope)
    ReorderableList(mode, moves, listState, places, handles, lift, keyOfRow, notMoved, saved)
  }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = list.active,
    onBackCompleted = list::back,
  )
  return list
}

@Composable
fun <T> ReorderableColumn(
  list: ReorderableList,
  rows: List<T>,
  identity: RowIdentity<T>,
  contentPadding: PaddingValues,
  modifier: Modifier = Modifier,
  content: ReorderableListScope<T>.() -> Unit,
) {
  val order = RowOrder(
    list,
    rows.map(identity.id),
    rows.associate { identity.id(it) to identity.name(it) },
    GlorianaTheme.motion.spatial.default.spec(),
  )
  FollowArrangedOrder(order)
  LaunchedEffect(list, rows.size) { list.rowsListed(rows.size) }
  LaunchedEffect(list, list.active) { if (!list.active) list.lift.putBack() }
  val currentOrder by rememberUpdatedState(order)
  val haptics = LocalHapticFeedback.current
  val dragModifier = if (list.active) {
    Modifier.pointerInput(list) {
      dragRowInList(
        rows = { currentOrder },
        hitAt = { pointerId, position ->
          list.handles.takePressed(pointerId)?.let(RowHit<Uuid>::Handle)
            ?: list.places.keyAt(position.y, currentOrder.shown)?.let(RowHit<Uuid>::Body)
        },
        onLongPressLift = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
      )
    }
  } else {
    Modifier
  }
  Box(modifier.then(dragModifier)) {
    KeyedColumn(list, contentPadding, Modifier.fillMaxSize()) {
      ReorderableListScope(this, order, rows, identity.id).content()
    }
    val saved = list.saved
    ReorderAnnouncement(order, saved?.let { ReorderNews(movedText(order, it.name, it.id), it.serial) })
  }
}

class RowIdentity<T>(val id: (T) -> Uuid, val name: (T) -> String)

class ReorderableListScope<T> internal constructor(
  scope: LazyListScope,
  private val order: RowOrder,
  private val rows: List<T>,
  private val id: (T) -> Uuid,
) : LazyListScope by scope {
  val reordering: Boolean get() = order.active

  fun reorderableRows(row: @Composable LazyItemScope.(T, ReorderRow) -> Unit) {
    val rowOrder = order
    val idOf = id
    rowOrder.notMoved?.let { notMoved ->
      item(key = NOT_MOVED_KEY) { NotMovedNote(notMoved, rowOrder::dismiss, Modifier.listMotion(this)) }
    }
    val byId = rows.associateBy(idOf)
    items(rowOrder.shown.mapNotNull(byId::get), key = { rowOrder.keyOf(idOf(it)) }) { shown ->
      val rowId = idOf(shown)
      row(shown, ReorderRow(rowOrder, rowId, Modifier.reorderRow(this, rowOrder, rowId)))
    }
  }
}

class ReorderRow internal constructor(private val order: RowOrder, private val id: Uuid, val modifier: Modifier) {
  fun onClick(open: () -> Unit): (() -> Unit)? = if (order.active) null else open

  fun trailing(content: (@Composable () -> Unit)?): (@Composable () -> Unit)? = if (order.active) null else content

  fun avatar(content: @Composable () -> Unit): @Composable () -> Unit = {
    HandleThenAvatar(order, id, avatar = content)
  }
}
