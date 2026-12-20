package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.theme.MotionSpring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun LazyListScope.latestMessageRow(
  message: ShownMessage,
  context: BubbleContext,
  motion: RowMotion,
  moves: SectionMoves,
) {
  val list = moves.list
  val rowKey = message.id.toString()
  item(key = rowKey) {
    var height by remember(message.id) { mutableIntStateOf(0) }
    val anchor = Modifier.animatedItem(this, motion).onGloballyPositioned { coordinates ->
      val previous = height
      height = coordinates.size.height
      val growth = (height - previous).takeIf { previous > 0 && it > 0 }
      val scrolledUp = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset > 0
      if (growth != null && scrolledUp && !moves.inProgress) list.dispatchRawDelta(growth.toFloat())
    }
    KeepHeaderWhileSectionsMove(moves, rowKey) {
      MessageRow(message, context, anchor)
    }
  }
}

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
