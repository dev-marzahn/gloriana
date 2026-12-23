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
  private val input = FocusRequester()
  private val end = FocusRequester()
  private var focusedPart by mutableStateOf<FocusRequester?>(null)

  val movingEnd = movableContentOf { content: @Composable () -> Unit ->
    Box(Modifier.focusRequester(end)) { content() }
  }

  fun Modifier.keepingFocus(shown: Boolean): Modifier {
    val partFocusedBefore = focusedPart
    return onceLaidOut(shown) { partFocusedBefore?.requestFocus() }
      .onFocusChanged(::noticeFocus)
      .focusRequester(input)
  }

  private fun noticeFocus(state: FocusState) {
    focusedPart = when {
      state.isFocused -> input
      state.hasFocus -> end
      else -> null
    }
  }
}
