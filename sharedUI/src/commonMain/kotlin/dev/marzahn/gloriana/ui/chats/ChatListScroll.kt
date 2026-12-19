package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionCloseAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionClose
import dev.marzahn.gloriana.ui.rendering.web.SectionCloseAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionClosing
import dev.marzahn.gloriana.ui.theme.MotionSpring

internal fun LazyListScope.latestMessageRow(
  message: ShownMessage,
  context: BubbleContext,
  motion: RowMotion,
  closes: SectionCloses,
) {
  val list = closes.list
  item(key = message.id.toString()) {
    var height by remember(message.id) { mutableIntStateOf(0) }
    val anchor = animatedItem(motion).onGloballyPositioned { coordinates ->
      val previous = height
      height = coordinates.size.height
      val growth = height - previous
      val scrolledUp = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset > 0
      if (previous > 0 && growth > 0 && scrolledUp) list.dispatchRawDelta(growth.toFloat())
    }
    KeepHeaderWhileClosing(closes) {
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
internal fun rememberSectionCloses(list: LazyListState): SectionCloses = remember(list) { SectionCloses(list) }

@Stable
internal class SectionCloses(val list: LazyListState) {
  private var active by mutableStateOf<SectionClose?>(null)
  val inProgress: Boolean get() = active != null

  fun start(fromPx: Int): SectionClose {
    active?.end()
    return SectionClose(
      fromPx,
      onHeightChange = { changePx -> list.dispatchRawDelta(changePx.toFloat()) },
      onEnd = { ended -> if (active === ended) active = null },
    ).also { active = it }
  }
}

@Composable
internal fun KeepHeaderWhileClosing(closes: SectionCloses, content: @Composable () -> Unit) {
  val row = remember(closes) { RowCloses(closes) }
  DisposableEffect(row) { onDispose(row::end) }
  CompositionLocalProvider(LocalSectionCloseAnchor provides row, content = content)
}

private class RowCloses(closes: SectionCloses) : SectionCloseAnchor {
  private val closing = SectionClosing(anchor = closes::start)

  override fun closing(fromPx: Int): SectionClose = closing.start(fromPx)

  fun end() = closing.end()
}

internal class RowMotion(val fade: MotionSpring?, val placement: MotionSpring?)
