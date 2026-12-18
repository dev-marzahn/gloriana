package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StandInProcess
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class ChatDraftProcessDeathTest {
  private lateinit var navigator: ShellNavigator

  private fun ComposeUiTest.openChat(library: LiveLibrary): StandInProcess {
    val id = runBlocking { library.startedChat() }
    val process = StandInProcess(this, onRestart = library::restart)
    setContent {
      process.Running {
        library.Show {
          navigator = rememberShellNavigator(Destination.Chats)
          Box(Modifier.size(400.dp, 800.dp)) {
            GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
          }
        }
      }
    }
    runOnUiThread { navigator.push(ChatRoute(id), Destination.Chats) }
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
    return process
  }

  private fun ComposeUiTest.type(draft: String) {
    onNode(hasSetTextAction()).performTextReplacement(draft)
    assertComposerHolds(draft)
  }

  private fun ComposeUiTest.assertComposerHolds(draft: String) {
    waitUntil(timeoutMillis = WAIT_MILLIS) {
      onAllNodes(hasSetTextAction() and hasText(draft)).fetchSemanticsNodes().isNotEmpty()
    }
    onNode(hasSetTextAction()).assertTextEquals(draft)
  }

  @Test
  fun aTypedDraftComesBackInTheComposerAfterProcessDeath() = runComposeUiTest {
    LiveLibrary.use { library ->
      val process = openChat(library)
      type("Half a thought")

      process.killAndReopen()

      assertComposerHolds("Half a thought")
    }
  }

  @Test
  fun theOpenChatsDraftShowsInItsChatsRowAgainAfterProcessDeath() = runComposeUiTest {
    LiveLibrary.use { library ->
      val process = openChat(library)
      type("Half a thought")

      process.killAndReopen()
      assertComposerHolds("Half a thought")
      runOnUiThread { navigator.pop(Destination.Chats) }

      waitUntil(timeoutMillis = WAIT_MILLIS) { rowsReading("Draft: Half a thought") == 1 }
    }
  }

  @Test
  fun otherChatsDraftsAreGoneAfterProcessDeath() = runComposeUiTest {
    LiveLibrary.use { library ->
      val open = runBlocking { library.startedChat() }
      val process = openChat(library)
      type("Left behind")
      runOnUiThread { navigator.pop(Destination.Chats) }
      waitUntil(timeoutMillis = WAIT_MILLIS) { rowsReading("Draft: Left behind") == 1 }
      runOnUiThread { navigator.push(ChatRoute(open), Destination.Chats) }
      type("Still open")

      process.killAndReopen()
      assertComposerHolds("Still open")
      runOnUiThread { navigator.pop(Destination.Chats) }

      waitUntil(timeoutMillis = WAIT_MILLIS) { rowsReading("Draft: Still open") == 1 }
      assertEquals(0, rowsReading("Draft: Left behind"))
    }
  }

  private fun ComposeUiTest.rowsReading(text: String) =
    onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

  @Test
  fun aDraftTypedAfterComingBackToTheChatIsTheOneKeptAfterProcessDeath() = runComposeUiTest {
    LiveLibrary.use { library ->
      val process = openChat(library)
      type("Half a thought")
      runOnUiThread { navigator.select(Destination.Library) }
      waitForIdle()
      runOnUiThread { navigator.select(Destination.Chats) }
      type("A whole thought")

      process.killAndReopen()

      assertComposerHolds("A whole thought")
    }
  }
}
