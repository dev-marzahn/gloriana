package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.show
import dev.marzahn.gloriana.ui.state.SavedStateRegistryHost
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoNodes
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

private object FrameAfterEveryYield : MonotonicFrameClock {
  override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
    yield()
    return onFrame(System.nanoTime())
  }
}

class RegexSetPagesOnStack(private val library: LiveLibrary) {
  private class ComposedPage(val route: RegexSetPart, val viewModel: RegexSetViewModel) {
    val cleared = CompletableDeferred<Unit>().also { cleared -> viewModel.addCloseable { cleared.complete(Unit) } }
  }

  private val navigator = ShellNavigator(
    Destination.entries.associateWith { mutableStateListOf(it.root) },
    mutableStateOf(Destination.Library),
    mutableStateOf(LibraryKind.RegexSets),
  )

  private val composed = MutableStateFlow<ComposedPage?>(null)

  suspend fun open(route: RegexSetPart): RegexSetViewModel {
    navigator.show(route.from.destination)
    navigator.push(route)
    return shown(route)
  }

  suspend fun replacedBy(route: RegexSetPart, change: () -> Unit): RegexSetViewModel {
    clearingTheShownPage(change)
    return shown(route)
  }

  suspend fun goBack() = clearingTheShownPage { navigator.pop(navigator.current) }

  suspend fun returnToRoot() = clearingTheShownPage { navigator.select(navigator.current) }

  private suspend fun clearingTheShownPage(change: () -> Unit) {
    val shown = checkNotNull(composed.value)
    change()
    withTimeout(HANG_LIMIT) { shown.cleared.await() }
  }

  private suspend fun shown(route: RegexSetPart): RegexSetViewModel {
    val page = withTimeout(HANG_LIMIT) { composed.filterNotNull().first { it.route == route } }.viewModel
    page.state.whenIt<RegexSetPageState.Shown> { it.route == route.page }
    return page
  }

  suspend fun compose() = coroutineScope {
    val applyWrites = Snapshot.registerGlobalWriteObserver { launch { Snapshot.sendApplyNotifications() } }
    val recomposer = Recomposer(coroutineContext)
    val composition = Composition(NoNodes, recomposer)
    try {
      val savedState = SavedStateRegistryHost(restored = null)
      val shown = SavedStateRegistryHost(restored = null).apply { lifecycle.currentState = Lifecycle.State.RESUMED }
      composition.setContent {
        library.Show {
          CompositionLocalProvider(
            LocalShellNavigator provides navigator,
            LocalLifecycleOwner provides shown,
            LocalSavedStateRegistryOwner provides savedState,
            LocalDensity provides Density(1f),
          ) {
            TopPage()
            RegexJsonReadsStopOnceTheirPagesClose(navigator)
          }
        }
      }
      withContext(FrameAfterEveryYield) { recomposer.runRecomposeAndApplyChanges() }
    } finally {
      composition.dispose()
      recomposer.cancel()
      applyWrites.dispose()
    }
  }

  @Composable
  private fun TopPage() {
    val decorators = listOf(rememberViewModelStoreNavEntryDecorator<NavKey>())
    val entries = Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { route ->
        NavEntry(route) { if (route is RegexSetPart) Page(route) }
      }
    }
    val shown = entries.getValue(navigator.current).last()
    key(shown.contentKey) { shown.Content() }
  }

  @Composable
  private fun Page(route: RegexSetPart) {
    val viewModel = rememberRegexSetPage(route)
    SideEffect(viewModel) { composed.value = ComposedPage(route, viewModel) }
  }
}

fun LiveLibrary.withRegexSetPages(test: suspend (RegexSetPagesOnStack) -> Unit) = runBlocking(Dispatchers.Main) {
  val pages = RegexSetPagesOnStack(this@withRegexSetPages)
  val composing = launch { pages.compose() }
  try {
    test(pages)
  } finally {
    composing.cancelAndJoin()
  }
}
