package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.pushedPages
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_setup
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.model_placeholder
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.setup_back
import dev.marzahn.gloriana.ui.resources.setup_begin
import dev.marzahn.gloriana.ui.resources.setup_chat_one
import dev.marzahn.gloriana.ui.resources.setup_continue
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.resources.setup_progress
import dev.marzahn.gloriana.ui.resources.setup_skip_setup
import dev.marzahn.gloriana.ui.resources.setup_step_character
import dev.marzahn.gloriana.ui.resources.setup_step_connection
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import dev.marzahn.gloriana.ui.resources.setup_you_title
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.resources.start_chat_start
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L
private const val A_TEMPLATE = "OpenRouter"

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class SetupScreenTest {
  private class BackInput : NavigationEventInput() {
    fun back() = dispatchOnBackCompleted()
  }

  private class Harness(val back: BackInput) {
    lateinit var navigator: ShellNavigator
  }

  private fun ComposeUiTest.showApp(library: LiveLibrary): Harness {
    val harness = Harness(BackInput())
    setContent {
      library.Show {
        val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
        remember { dispatcher.addInput(harness.back) }
        harness.navigator = rememberShellNavigator(Destination.Library)
        val gate by koinInject<FirstSetup>().gate.collectAsStateWithLifecycle()
        Box(Modifier.size(400.dp, 700.dp)) {
          GlorianaApp(koinEntryProvider(), navigator = harness.navigator, setupGate = gate)
        }
      }
    }
    return harness
  }

  private fun text(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

  private fun progress(step: StringResource, number: Int) = text(Res.string.setup_progress, number, 5, text(step))

  private fun ComposeUiTest.awaitText(text: String) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.click(text: String) = onNodeWithText(text).performClick()

  @Test
  fun skippingTheSetupLandsOnChatsAndEndsIt() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      val harness = showApp(library)
      awaitText(welcome)

      click(text(Res.string.setup_skip_setup))
      waitForIdle()

      assertEquals(Destination.Chats, harness.navigator.current)
      onNodeWithText(welcome).assertDoesNotExist()
      assertEquals(SetupGate.Ended, library.koin.get<FirstSetup>().gate.value)
    }
  }

  @Test
  fun theAppOpensAFreshLibraryOnTheSetupAndNotAfterItEnds() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      setContent { library.Show { App() } }
      awaitText(welcome)

      click(text(Res.string.setup_skip_setup))
      awaitText(text(Res.string.destination_chats))
      onNodeWithText(welcome).assertDoesNotExist()
    }
  }

  @Test
  fun aFreshSetupBeginsAtTheConnection() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      showApp(library)
      awaitText(text(Res.string.setup_begin))

      click(text(Res.string.setup_begin))

      awaitText(progress(Res.string.setup_step_connection, 2))
    }
  }

  @Test
  fun backLeavesAStepButNotTheWelcome() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      val back = text(Res.string.setup_back)
      val harness = showApp(library)
      awaitText(welcome)
      onNodeWithText(back).assertDoesNotExist()

      harness.back.back()
      waitForIdle()
      onNodeWithText(welcome).assertExists()

      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 2))
      click(back)
      awaitText(welcome)

      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 2))
      harness.back.back()
      awaitText(welcome)
    }
  }

  @Test
  fun systemBackOnAPushedConnectionPageClosesThePageAndKeepsTheStep() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(A_TEMPLATE)

      click(A_TEMPLATE)
      awaitText(text(Res.string.back_to_setup))
      harness.back.back()

      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Settings).isEmpty() }
      awaitText(progress(Res.string.setup_step_connection, 2))
      onNodeWithText(text(Res.string.setup_welcome_title)).assertDoesNotExist()
    }
  }

  @Test
  fun savingTheConnectionClosesItsPageAndMovesOn() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(A_TEMPLATE)
      click(A_TEMPLATE)
      awaitText(text(Res.string.back_to_setup))

      val placeholder = hasText(text(Res.string.model_placeholder))
      val model = hasSetTextAction() and (placeholder or hasAnyDescendant(placeholder))
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(model).fetchSemanticsNodes().isNotEmpty() }
      onAllNodes(model).onFirst().performTextReplacement("example/model")
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performScrollTo().performClick()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isNotEmpty() }
      assertEquals("example/model", library.connections().single().fields.model)
      awaitText(progress(Res.string.setup_step_character, 3))
      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Settings).isEmpty() }
    }
  }

  @Test
  fun aResumedSetupLeadsFromTheNameToTheFirstChatAndEndsWithIt() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      library.created("Work")
      runBlocking { library.importedCharacter("Ada") }
      val harness = showApp(library)
      awaitText(text(Res.string.setup_continue))

      click(text(Res.string.setup_continue))
      awaitText(text(Res.string.setup_you_title))
      click(text(Res.string.setup_next))
      awaitText(text(Res.string.setup_chat_one, "Ada"))
      click(text(Res.string.start_chat))
      awaitText(text(Res.string.start_chat_start))
      click(text(Res.string.start_chat_start))

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
      waitForIdle()
      assertEquals(Destination.Chats, harness.navigator.current)
    }
  }
}
