package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

@Stable
internal class FieldSwap {
  private val input = FocusRequester()
  private val end = FocusRequester()
  var focusedPart by mutableStateOf<FocusRequester?>(null)
    private set

  val inputModifier = Modifier
    .onFocusChanged { state ->
      focusedPart = when {
        state.isFocused -> input
        state.hasFocus -> end
        else -> null
      }
    }
    .focusRequester(input)
  val movingEnd = movableContentOf { content: @Composable () -> Unit ->
    Box(Modifier.focusRequester(end)) { content() }
  }
}

@Composable
internal fun rememberFieldSwap(shown: Boolean): FieldSwap {
  val swap = remember { FieldSwap() }
  val partFocusedBefore = swap.focusedPart
  LaunchedEffect(shown) { partFocusedBefore?.requestFocus() }
  return swap
}
