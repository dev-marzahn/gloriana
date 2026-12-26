package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

@Stable
internal class SliderPress {
  var pressed by mutableStateOf(false)
    private set
  var dragging by mutableStateOf(false)
    private set

  suspend fun AwaitPointerEventScope.follow(onSelect: (x: Float) -> Unit) {
    val down = awaitFirstDown()
    pressed = true
    try {
      val dragStart = awaitSidewaysDrag(down)
      if (dragStart == null) {
        selectTap(down, onSelect)
      } else {
        dragging = true
        onSelect(dragStart.position.x)
        dragStart.consume()
        horizontalDrag(dragStart.id) { change ->
          onSelect(change.position.x)
          change.consume()
        }
      }
    } finally {
      pressed = false
      dragging = false
    }
  }

  private suspend fun AwaitPointerEventScope.awaitSidewaysDrag(down: PointerInputChange): PointerInputChange? {
    var change = down
    var moved = Offset.Zero
    while (maxOf(abs(moved.x), abs(moved.y)) <= viewConfiguration.touchSlop) {
      change = awaitPointerEvent().changes.firstOrNull { it.id == down.id && it.pressed && !it.isConsumed }
        ?: return null
      moved = change.position - down.position
    }
    return change.takeIf { abs(moved.x) >= abs(moved.y) }
  }

  private fun AwaitPointerEventScope.selectTap(down: PointerInputChange, onSelect: (x: Float) -> Unit) {
    val last = currentEvent.changes.firstOrNull { it.id == down.id } ?: return
    val stayed = (last.position - down.position).getDistance() <= viewConfiguration.touchSlop
    if (last.pressed || last.isConsumed || !stayed) return
    onSelect(down.position.x)
    last.consume()
  }
}

@Composable
internal fun Modifier.sliderPress(press: SliderPress, enabled: Boolean, onSelect: (x: Float) -> Unit): Modifier {
  val select by rememberUpdatedState(onSelect)
  if (!enabled) return this
  return pointerInput(press) {
    awaitEachGesture { with(press) { follow { x -> select(x) } } }
  }
}
