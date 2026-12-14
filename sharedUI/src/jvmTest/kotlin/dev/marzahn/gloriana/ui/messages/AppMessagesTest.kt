package dev.marzahn.gloriana.ui.messages

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AppMessagesTest {
  private fun navigator() = ShellNavigator(
    Destination.entries.associateWith { mutableListOf(it.root) },
    mutableStateOf(Destination.Library),
    mutableStateOf(LibraryKind.Characters),
  )

  @Test
  fun showUsesShortDurationWithoutAction() = runTest {
    val hostState = SnackbarHostState()
    val job = launch { hostState.show(AppMessage("Saved."), navigator()) }
    runCurrent()

    val data = checkNotNull(hostState.currentSnackbarData)
    assertEquals("Saved.", data.visuals.message)
    assertNull(data.visuals.actionLabel)
    assertEquals(SnackbarDuration.Short, data.visuals.duration)

    data.dismiss()
    job.join()
  }

  @Test
  fun showUsesLongDurationWithActionCallsOnShownBeforePerform() = runTest {
    val hostState = SnackbarHostState()
    val navigator = navigator()
    val events = mutableListOf<String>()
    val message = AppMessage("Sera was imported.", MessageAction("Open") { events.add("perform") })

    val dismissedJob = launch { hostState.show(message, navigator) { events.add("shown") } }
    runCurrent()
    val first = checkNotNull(hostState.currentSnackbarData)
    assertEquals("Sera was imported.", first.visuals.message)
    assertEquals("Open", first.visuals.actionLabel)
    assertEquals(SnackbarDuration.Long, first.visuals.duration)
    first.dismiss()
    dismissedJob.join()
    assertEquals(listOf("shown"), events)

    events.clear()
    val clickedJob = launch { hostState.show(message, navigator) { events.add("shown") } }
    runCurrent()
    checkNotNull(hostState.currentSnackbarData).performAction()
    clickedJob.join()
    assertEquals(listOf("shown", "perform"), events)
  }
}
