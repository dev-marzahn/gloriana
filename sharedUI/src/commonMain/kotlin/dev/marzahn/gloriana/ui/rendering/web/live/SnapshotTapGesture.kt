package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

@Composable
internal fun Modifier.tapWithoutStealingLongPress(onTap: () -> Unit): Modifier {
  val latestOnTap by rememberUpdatedState(onTap)
  return semantics {
    onClick {
      latestOnTap()
      true
    }
  }.pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      var cancelled = false
      while (!cancelled) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        if (change == null || change.isConsumed) {
          cancelled = true
        } else if ((change.position - down.position).getDistance() > touchSlop) {
          cancelled = true
        } else if (change.changedToUpIgnoreConsumed()) {
          if (change.uptimeMillis - down.uptimeMillis < longPressTimeoutMs) {
            change.consume()
            latestOnTap()
          }
          cancelled = true
        }
      }
    }
  }
}
