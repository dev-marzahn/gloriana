package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner

class BackInput : NavigationEventInput() {
  fun start() = dispatchOnBackStarted(NavigationEvent(swipeEdge = NavigationEvent.EDGE_RIGHT))

  fun progress(fraction: Float) =
    dispatchOnBackProgressed(NavigationEvent(swipeEdge = NavigationEvent.EDGE_RIGHT, progress = fraction))

  fun cancel() = dispatchOnBackCancelled()

  fun back() = dispatchOnBackCompleted()
}

@Composable
fun InstallBackInput(input: BackInput) {
  val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
  remember(dispatcher, input) { dispatcher.addInput(input) }
}

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.pressBack(input: BackInput) = runOnIdle { input.back() }
