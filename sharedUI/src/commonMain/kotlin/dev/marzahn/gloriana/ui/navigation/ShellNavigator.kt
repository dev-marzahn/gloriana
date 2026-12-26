package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack

@Stable
class ShellNavigator(
  private val stacks: Map<Destination, MutableList<NavKey>>,
  currentState: MutableState<Destination>,
  libraryKindState: MutableState<LibraryKind>,
  internal val unsaved: UnsavedGuards = UnsavedGuards(),
) {

  var current: Destination by currentState
    private set

  var libraryKind: LibraryKind by libraryKindState
    private set

  val pendingLeave: PendingLeave? get() = unsaved.pending

  val unsavedPages: List<UnsavedPage> get() = unsaved.pages

  fun stack(destination: Destination): List<NavKey> = stacks.getValue(destination)

  val atRoot: Boolean get() = isAtRoot(current)

  val depth: Int get() = stack(current).lastIndex

  val canLeaveToHome: Boolean get() = atRoot && current != Destination.Home

  internal var unansweredReselect: Destination? by mutableStateOf(null)
    private set

  fun select(destination: Destination) {
    if (destination == current) {
      returnToRoot(destination) { unansweredReselect = destination }
    } else {
      current = destination
    }
  }

  internal fun answerReselect() {
    unansweredReselect = null
  }

  fun showLibraryKind(kind: LibraryKind, then: () -> Unit = {}) {
    current = Destination.Library
    returnToRoot(Destination.Library) {
      libraryKind = kind
      answerReselect()
      then()
    }
  }

  fun push(key: NavKey, destination: Destination = current) {
    stacks.getValue(destination).add(key)
  }

  fun returnToRoot(destination: Destination, then: () -> Unit = {}) {
    leaving(destination) {
      stacks.getValue(destination).popToRoot()
      then()
    }
  }

  fun pop(destination: Destination) {
    val stack = stacks.getValue(destination)
    if (stack.size <= 1) return
    unsaved.askAbout(listOf(stack.last()), back = destination) {
      leaveAndForget { stack.removeAt(stack.lastIndex) }
    }
  }

  fun leaving(destination: Destination, dropping: List<NavKey> = pushedPages(destination), leave: () -> Unit) {
    unsaved.askAbout(dropping) { leaveAndForget(leave) }
  }

  fun replaceWithoutAsking(destination: Destination, shown: NavKey, with: NavKey) {
    leaveAndForget {
      val stack = stacks.getValue(destination)
      val index = stack.indexOf(shown)
      if (index > 0) stack[index] = with
    }
  }

  fun closeWithoutAsking(destination: Destination, shown: NavKey) {
    leaveAndForget {
      val stack = stacks.getValue(destination)
      val index = stack.indexOf(shown)
      if (index > 0) while (stack.size > index) stack.removeAt(stack.lastIndex)
    }
  }

  private fun leaveAndForget(leave: () -> Unit) {
    leave()
    unsaved.keepOnly(stacks.values.flatten().toSet())
  }
}

fun ShellNavigator.show(destination: Destination) {
  if (current != destination) select(destination)
}

fun ShellNavigator.leaveToHome() {
  if (canLeaveToHome) select(Destination.Home)
}

fun ShellNavigator.isAtRoot(destination: Destination): Boolean = stack(destination).size == 1

fun ShellNavigator.allPages(): List<NavKey> = Destination.entries.flatMap(::stack)

fun ShellNavigator.showsAnywhere(page: (NavKey) -> Boolean): Boolean =
  Destination.entries.any { stack(it).any(page) }

fun ShellNavigator.pushedPages(destination: Destination): List<NavKey> = stack(destination).drop(1)

fun ShellNavigator.detailPage(destination: Destination): NavKey? = pushedPages(destination).lastOrNull()

fun ShellNavigator.closePushedPagesWithoutAsking(destination: Destination) {
  pushedPages(destination).firstOrNull()?.let { closeWithoutAsking(destination, it) }
}

fun ShellNavigator.replaceTop(destination: Destination, key: NavKey) {
  val currentStack = stack(destination)
  if (currentStack.size == 2 && currentStack.last() == key) return
  returnToRoot(destination) { push(key, destination) }
}

private fun MutableList<NavKey>.popToRoot() {
  while (size > 1) removeAt(lastIndex)
}

val LocalShellNavigator = staticCompositionLocalOf<ShellNavigator> { error("No Shell above this screen") }

private class BackQuestionViewModel : ViewModel() {
  val destination = mutableStateOf<Destination?>(null)
}

@Composable
internal fun rememberShellNavigator(start: Destination): ShellNavigator {
  val stacks = Destination.entries.associateWith { rememberNavBackStack(backStackConfiguration, it.root) }
  val current = rememberSaveable { mutableStateOf(start) }
  val libraryKind = rememberSaveable { mutableStateOf(LibraryKind.Characters) }
  val pendingBack = viewModel { BackQuestionViewModel() }.destination
  return remember(stacks, current, libraryKind, pendingBack) {
    ShellNavigator(stacks, current, libraryKind, UnsavedGuards(pendingBack))
  }
}
