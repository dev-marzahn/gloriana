package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.theme.MotionSpring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LazyListState.atLatest: Boolean
  get() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

internal fun LazyListState.showLatestMessage() = requestScrollToItem(0)

@Composable
internal fun rememberReadingPlace(moves: SectionMoves, rows: List<MessageListRow>): ReadingPlace {
  val place = rememberSaveable(moves, saver = ReadingPlace.saver(moves)) {
    ReadingPlace(moves, ReadingAnchor.OnScreen(latest = null))
  }
  DisposableEffect(place, rows) {
    place.findIn(rows)
    onDispose {}
  }
  return place
}

@Stable
internal class ReadingPlace(private val moves: SectionMoves, anchor: ReadingAnchor) {
  private val list = moves.list
  private var anchor by mutableStateOf(anchor)
  private val returnedTo get() = anchor as? ReadingAnchor.ReturnedTo
  private var scrolling = false
  val returning: Boolean by derivedStateOf { returnedTo != null }

  fun findIn(rows: List<MessageListRow>) {
    val returned = returnedTo ?: return
    val index = rows.indexOfFirst { it.key == returned.place.key }
    when {
      index < 0 -> anchorOnScreen()
      returned.laidOutPx == null -> list.requestScrollToItem(index, returned.place.scrolledPastPx)
    }
  }

  fun stopReturning() {
    if (returning) anchorOnScreen()
  }

  fun textLaidOut(key: String) {
    anchor = returnedTo?.takeIf { it.place.key == key }?.withTextLaidOut() ?: return
    stopReturningAtLatest()
  }

  fun keepAfterLayout() {
    if (scrolling) return
    when (val current = anchor) {
      is ReadingAnchor.ReturnedTo ->
        if (list.isScrollInProgress || moves.inProgress) anchorOnScreen() else putBack(current)
      is ReadingAnchor.OnScreen -> {
        anchorOnScreen()
        if (!moves.inProgress) scrollBy(current.growthScrolledInto(list))
      }
    }
  }

  private fun putBack(returned: ReadingAnchor.ReturnedTo) {
    val place = returned.place
    val scrolledPastItsNewHeight = returned.laidOutPx == null && place.rowIn(list) == null
    if (scrolledPastItsNewHeight) scrollBy(-place.scrolledPastPx)
    val row = place.rowIn(list) ?: return anchorOnScreen()
    if (row.size != returned.laidOutPx) {
      anchor = returned.withHeight(row.size)
      scrollBy(row.topPx - place.topPx)
    }
    stopReturningAtLatest()
  }

  private fun scrollBy(px: Int) {
    if (px == 0) return
    scrolling = true
    try {
      list.dispatchRawDelta(px.toFloat())
    } finally {
      scrolling = false
    }
  }

  private fun stopReturningAtLatest() {
    if (returnedTo?.textLaidOut == true && list.atLatest) anchorOnScreen()
  }

  private fun anchorOnScreen() {
    anchor = ReadingAnchor.OnScreen(list.latestRow)
  }

  private fun toReturnTo(): MessagePlace? = when (val current = anchor) {
    is ReadingAnchor.ReturnedTo -> current.place
    is ReadingAnchor.OnScreen -> list.messageScrolledUpTo()
  }

  companion object {
    fun saver(moves: SectionMoves): Saver<ReadingPlace, Any> = listSaver(
      save = { reading -> reading.toReturnTo()?.let { listOf(it.key, it.topPx, it.scrolledPastPx) }.orEmpty() },
      restore = { (key, topPx, scrolledPastPx) ->
        val place = MessagePlace(key as String, topPx as Int, scrolledPastPx as Int)
        ReadingPlace(moves, ReadingAnchor.ReturnedTo(place, laidOutPx = null, textLaidOut = false))
      },
    )
  }
}

internal sealed interface ReadingAnchor {
  class ReturnedTo(val place: MessagePlace, val laidOutPx: Int?, val textLaidOut: Boolean) : ReadingAnchor {
    fun withHeight(px: Int) = ReturnedTo(place, laidOutPx = px, textLaidOut)

    fun withTextLaidOut() = ReturnedTo(place, laidOutPx, textLaidOut = true)
  }

  class OnScreen(private val latest: LazyListItemInfo?) : ReadingAnchor {
    fun growthScrolledInto(list: LazyListState): Int {
      val scrolledInto = list.firstVisibleItemIndex == 0 && !list.atLatest
      val now = list.latestRow
      val sameRow = latest != null && now != null && now.key == latest.key
      return if (scrolledInto && sameRow) (now.size - latest.size).coerceAtLeast(0) else 0
    }
  }
}

internal class MessagePlace(val key: String, val topPx: Int, val scrolledPastPx: Int) {
  fun rowIn(list: LazyListState): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
}

private val LazyListItemInfo.topPx: Int get() = offset + size

private val LazyListState.latestRow: LazyListItemInfo?
  get() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }

private fun LazyListState.messageScrolledUpTo(): MessagePlace? =
  layoutInfo.visibleItemsInfo
    .firstOrNull { !atLatest && it.index >= firstVisibleItemIndex && it.key != MessageListRow.Divider.key }
    ?.let { MessagePlace(it.key.toString(), it.topPx, scrolledPastPx = -it.offset) }

internal suspend fun LazyListState.glideToLatest(spec: AnimationSpec<Float>) {
  val distance = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset else layoutInfo.viewportSize.height
  if (firstVisibleItemIndex > 0) scrollToItem(0, distance)
  animateScrollBy(-distance.toFloat(), spec)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberChatListState(): LazyListState = rememberLazyListState(
  cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 1f) },
)

@Composable
internal fun rememberSectionMoves(list: LazyListState, reducedMotion: Boolean = false): SectionMoves {
  val frames = rememberCoroutineScope()
  return remember(list, frames, reducedMotion) {
    SectionMoves(list, frames, if (reducedMotion) SectionReveal(scope = frames) else SectionReveal.Immediate)
  }
}

@Stable
internal class SectionMoves(
  val list: LazyListState,
  private val frames: CoroutineScope,
  val reveal: SectionReveal = SectionReveal.Immediate,
) {
  private var active by mutableStateOf<SectionMove?>(null)
  val inProgress: Boolean get() = active != null

  fun start(fromPx: Int, rowKey: Any): SectionMove {
    active?.end()
    val hold = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey }
      ?.let { row -> RowTopHold(list, rowKey, row.offset + row.size, row.size) }
      ?: ShrinkHold(list)
    return SectionMove(fromPx, onHeightChange = hold::follow, onEnd = ::settleAfterItsLastFrame).also { active = it }
  }

  private fun settleAfterItsLastFrame(ended: SectionMove) {
    frames.launch {
      withFrameNanos {}
      if (active === ended) active = null
    }
  }
}

private fun interface HeaderHold {
  fun follow(changePx: Int)
}

private class RowTopHold(
  private val list: LazyListState,
  private val rowKey: Any,
  private val heldTopPx: Int,
  startHeightPx: Int,
) : HeaderHold {
  private var heightPx = startHeightPx
  private val fallback = ShrinkHold(list)

  override fun follow(changePx: Int) {
    heightPx += changePx
    val row = list.layoutInfoIncludingThisFramesScrolls().visibleItemsInfo.firstOrNull { it.key == rowKey }
      ?: return fallback.follow(changePx)
    val drift = row.offset + heightPx - heldTopPx
    if (drift != 0) list.dispatchRawDelta(drift.toFloat())
  }
}

private fun LazyListState.layoutInfoIncludingThisFramesScrolls(): LazyListLayoutInfo {
  Snapshot.sendApplyNotifications()
  return layoutInfo
}

private class ShrinkHold(private val list: LazyListState) : HeaderHold {
  private var shrinkPastListEndPx = 0f

  override fun follow(changePx: Int) {
    if (changePx < 0) {
      val scrolled = list.dispatchRawDelta(changePx.toFloat())
      shrinkPastListEndPx += scrolled - changePx
    } else {
      val regained = minOf(changePx.toFloat(), shrinkPastListEndPx)
      shrinkPastListEndPx -= regained
      val growth = changePx - regained
      if (growth > 0) list.dispatchRawDelta(growth)
    }
  }
}

@Composable
internal fun KeepHeaderWhileSectionsMove(moves: SectionMoves, rowKey: Any, content: @Composable () -> Unit) {
  val row = remember(moves, rowKey) { RowMoves(moves, rowKey) }
  DisposableEffect(row) { onDispose(row::end) }
  CompositionLocalProvider(LocalSectionMoveAnchor provides row, content = content)
}

private class RowMoves(moves: SectionMoves, rowKey: Any) : SectionMoveAnchor {
  override val reveal: SectionReveal = moves.reveal
  private val moving = SectionMoving(anchor = { fromPx -> moves.start(fromPx, rowKey) })

  override fun moving(fromPx: Int): SectionMove = moving.start(fromPx)

  fun end() = moving.end()
}

internal class RowMotion(val fade: MotionSpring?, val placement: MotionSpring?)
