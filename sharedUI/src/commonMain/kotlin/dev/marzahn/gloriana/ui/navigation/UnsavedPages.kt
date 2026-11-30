package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey

class UnsavedPage(
  val leavingTitle: String,
  val leavingMessage: String,
  val quittingName: String,
  val discard: () -> Unit,
)

class PendingLeave(val page: UnsavedPage, val discardAndLeave: () -> Unit, val keepEditing: () -> Unit)

internal typealias UnsavedPageGuard = () -> UnsavedPage?

private class DraftGuard(val draft: Any, val page: UnsavedPageGuard)

@Stable
class UnsavedGuards {
  private val guards = mutableMapOf<NavKey, DraftGuard>()

  var pending: PendingLeave? by mutableStateOf(null)
    private set

  val pages: List<UnsavedPage>
    get() = guards.values.groupBy { it.draft }.values
      .mapNotNull { sameDraft -> sameDraft.firstNotNullOfOrNull { it.page() } }

  internal fun guard(key: NavKey, draft: Any = key, guard: UnsavedPageGuard) {
    guards[key] = DraftGuard(draft, guard)
  }

  internal fun keepOnly(shown: Set<NavKey>) {
    guards.keys.retainAll(shown)
  }

  internal fun askAbout(dropping: List<NavKey>, proceed: () -> Unit) {
    val firstUnsaved = dropping.withIndex().firstNotNullOfOrNull { (index, key) ->
      guards[key]?.page?.invoke()?.let { index to it }
    }
    if (firstUnsaved == null) {
      pending = null
      proceed()
      return
    }
    val (index, page) = firstUnsaved
    pending = PendingLeave(
      page = page,
      discardAndLeave = {
        page.discard()
        askAbout(dropping.drop(index + 1), proceed)
      },
      keepEditing = { pending = null },
    )
  }
}

class QuitRequest(val quit: () -> Unit, val stay: () -> Unit)

@Stable
class QuitRequests {
  var pending: QuitRequest? by mutableStateOf(null)
    private set

  fun request(quit: () -> Unit, stay: () -> Unit = {}) {
    if (pending == null) pending = QuitRequest(quit, stay) else stay()
  }

  fun quit() {
    pending?.let {
      pending = null
      it.quit()
    }
  }

  fun stay() {
    pending?.let {
      pending = null
      it.stay()
    }
  }
}

@Composable
fun GuardUnsavedChanges(route: NavKey, page: UnsavedPage?) {
  GuardUnsavedChanges(route) { page }
}

@Composable
fun GuardUnsavedChanges(route: NavKey, draft: Any = route, page: () -> UnsavedPage?) {
  val navigator = LocalShellNavigator.current
  val current by rememberUpdatedState(page)
  LaunchedEffect(navigator, route, draft) { navigator.unsaved.guard(route, draft) { current() } }
}
