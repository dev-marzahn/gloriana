package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import dev.marzahn.gloriana.ui.components.onceLaidOut
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
internal class JanitorSearchActions(
  private val scope: CoroutineScope,
  private val gridState: LazyGridState,
  private val headerState: JanitorPinnedHeaderState,
  private val searchFocus: FocusRequester,
  private val signedIn: State<Boolean>,
) {
  private var focusPending by mutableStateOf(false)

  val focusDue: Boolean get() = focusPending && !headerState.collapsed

  fun focusSearch() {
    val wasCollapsed = headerState.collapsed
    headerState.expand()
    if (signedIn.value) {
      if (wasCollapsed) focusPending = true else searchFocus.requestFocus()
    }
  }

  fun scrollToTopAndFocusSearch() {
    scope.launch { gridState.scrollToItem(0) }
    focusSearch()
  }

  fun takeDueFocus() {
    if (!focusDue) return
    focusPending = false
    searchFocus.requestFocus()
  }
}

@Composable
internal fun rememberJanitorSearchActions(
  signedIn: Boolean,
  gridState: LazyGridState,
  headerState: JanitorPinnedHeaderState,
  searchFocus: FocusRequester,
): JanitorSearchActions {
  val scope = rememberCoroutineScope()
  val currentSignedIn = rememberUpdatedState(signedIn)
  return remember(scope, gridState, headerState, searchFocus) {
    JanitorSearchActions(scope, gridState, headerState, searchFocus, currentSignedIn)
  }
}

internal fun Modifier.searchFocusing(actions: JanitorSearchActions, slashFocusesSearch: Boolean): Modifier {
  val focusing = onceLaidOut(actions.focusDue, action = actions::takeDueFocus)
  if (!slashFocusesSearch) return focusing
  return focusing.onKeyEvent { event ->
    (event.type == KeyEventType.KeyDown && event.key == Key.Slash).also { if (it) actions.focusSearch() }
  }
}
