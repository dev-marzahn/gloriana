package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.testing.StandInProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@HeavyUi
@OptIn(ExperimentalTestApi::class)
class LeaveQuestionTest {
  @Test
  fun editingAfterProcessDeathDoesNotReplayBackFromTheLostDraft() = runComposeUiTest {
    val draft = mutableStateOf<UnsavedPage?>(UnsavedPage("Discard?", "First edit", "Model settings") {})
    val process = StandInProcess(this) { draft.value = null }
    lateinit var navigator: ShellNavigator
    setContent {
      process.Running {
        navigator = rememberShellNavigator(Destination.Settings)
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          if (!navigator.atRoot) GuardUnsavedChanges(ModelSettingsRoute) { draft.value }
        }
      }
    }
    waitForIdle()
    navigator.push(ModelSettingsRoute)
    waitForIdle()
    navigator.pop(Destination.Settings)
    assertNotNull(navigator.pendingLeave)
    process.killAndReopen()
    assertNull(navigator.pendingLeave)
    draft.value = UnsavedPage("Discard?", "New edit", "Model settings") {}
    waitForIdle()
    assertNull(navigator.pendingLeave)
    navigator.pop(Destination.Settings)
    assertEquals(draft.value, assertNotNull(navigator.pendingLeave).page)
  }

  @Test
  fun backAsksAgainOnTheRecreatedPageAndBothChoicesUseTheRestoredStack() = runComposeUiTest {
    val process = StandInProcess(this)
    lateinit var navigator: ShellNavigator
    var discardedBy: ShellNavigator? = null
    setContent {
      process.Running {
        val shell = rememberShellNavigator(Destination.Settings)
        navigator = shell
        CompositionLocalProvider(LocalShellNavigator provides shell) {
          if (!shell.atRoot) {
            val page = remember { UnsavedPage("Discard?", "Not saved", "Model settings") { discardedBy = shell } }
            GuardUnsavedChanges(ModelSettingsRoute) { page }
          }
        }
      }
    }
    waitForIdle()
    navigator.push(ModelSettingsRoute)
    waitForIdle()
    navigator.pop(Destination.Settings)
    assertNotNull(navigator.pendingLeave)
    process.recreateActivity()
    assertNotNull(navigator.pendingLeave).keepEditing()
    assertNull(discardedBy)
    assertNull(navigator.pendingLeave)
    assertEquals(ModelSettingsRoute, navigator.detailPage(Destination.Settings))

    navigator.pop(Destination.Settings)
    process.recreateActivity()
    assertNotNull(navigator.pendingLeave).discardAndLeave()
    assertEquals(navigator, discardedBy)
    assertTrue(navigator.atRoot)
    assertNull(navigator.pendingLeave)
  }
}
