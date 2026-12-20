package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import dev.marzahn.gloriana.ui.theme.LookMotion

internal fun LazyListScope.latestMessageRow(
  message: ShownMessage,
  context: BubbleContext,
  motion: LookMotion?,
  list: LazyListState,
) {
  item(key = message.id.toString()) {
    var height by remember(message.id) { mutableIntStateOf(0) }
    val anchor = Modifier.animatedItem(this, motion).onGloballyPositioned { coordinates ->
      val previous = height
      height = coordinates.size.height
      val growth = height - previous
      val scrolledUp = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset > 0
      if (previous > 0 && growth > 0 && scrolledUp) list.dispatchRawDelta(growth.toFloat())
    }
    MessageRow(message, context, anchor)
  }
}

internal suspend fun LazyListState.glideToLatest(spec: AnimationSpec<Float>) {
  val distance = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset else layoutInfo.viewportSize.height
  if (firstVisibleItemIndex > 0) scrollToItem(0, distance)
  animateScrollBy(-distance.toFloat(), spec)
}
