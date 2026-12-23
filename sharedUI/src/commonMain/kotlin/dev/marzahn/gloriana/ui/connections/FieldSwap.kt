package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import dev.marzahn.gloriana.ui.components.onceLaidOut

@Stable
internal class FieldSwap {
  val input = FocusRequester()
  private val end = FocusRequester()
  var focusedPart by mutableStateOf<FocusRequester?>(null)
    private set

  val movingEnd = movableContentOf { content: @Composable () -> Unit ->
    Box(Modifier.focusRequester(end)) { content() }
  }

  fun noticeFocus(state: FocusState) {
    focusedPart = when {
      state.isFocused -> input
      state.hasFocus -> end
      else -> null
    }
  }
}

internal fun Modifier.keepingFocus(swap: FieldSwap, shown: Boolean): Modifier {
  val partFocusedBefore = swap.focusedPart
  return onceLaidOut(shown) { partFocusedBefore?.requestFocus() }
    .onFocusChanged(swap::noticeFocus)
    .focusRequester(swap.input)
}
