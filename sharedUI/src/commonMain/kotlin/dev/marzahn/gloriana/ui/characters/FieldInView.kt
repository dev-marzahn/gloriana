package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.collectLatest

@Stable
class FieldInView {
  val focus = FocusRequester()

  internal val view = BringIntoViewRequester()

  suspend fun show() {
    focus.requestFocus()
    view.bringIntoView()
  }
}

@Composable
fun KeptInViewWhileFocused(
  modifier: Modifier = Modifier,
  view: BringIntoViewRequester = remember { BringIntoViewRequester() },
  content: @Composable () -> Unit,
) {
  var focused by remember { mutableStateOf(false) }
  var height by remember { mutableIntStateOf(0) }
  val ime = WindowInsets.ime
  val density = LocalDensity.current
  LaunchedEffect(view, focused) {
    if (focused) snapshotFlow { ime.getBottom(density) to height }.collectLatest { view.bringIntoView() }
  }
  Box(
    modifier
      .bringIntoViewRequester(view)
      .onFocusChanged { focused = it.hasFocus }
      .onSizeChanged { height = it.height },
  ) {
    content()
  }
}
