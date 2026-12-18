package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRenameResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class RenamedChatInChatsTest {
  private class Shown {
    var run by mutableIntStateOf(0)
    lateinit var navigator: ShellNavigator
  }

  private fun ComposeUiTest.showChats(library: LiveLibrary): Shown {
    val shown = Shown()
    setContent {
      key(shown.run) {
        library.Show {
          shown.navigator = rememberShellNavigator(Destination.Chats)
          Box(Modifier.size(400.dp, 800.dp)) {
            GlorianaApp(koinEntryProvider(), shown.navigator, EscapeKey(), messages = koinInject())
          }
        }
      }
    }
    return shown
  }

  private fun ComposeUiTest.awaitText(text: String) = waitUntil(timeoutMillis = WAIT_MILLIS) {
    onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  }

  private fun LiveLibrary.characterOf(chatId: Uuid): Uuid = runBlocking {
    assertNotNull(koin.get<ChatRepository>().chat(chatId).first()).characterIds.single()
  }

  @Test
  fun aRenamedChatShowsItsTitleInChatsAndStillDoesAfterARestart() = LiveLibrary.use { library ->
    runComposeUiTest {
      val id = runBlocking { library.startedChat() }
      val title = assertIs<ChatTitleCheck.Valid>(ChatTitle.check("A walk with Ada")).title
      val shown = showChats(library)
      awaitText("Ada")

      assertEquals(ChatRenameResult.Renamed, runBlocking { library.koin.get<ChatRepository>().rename(id, title) })
      awaitText("A walk with Ada")

      library.restart()
      runOnIdle { shown.run++ }
      awaitText("A walk with Ada")
    }
  }

  @Test
  fun aRenamedCharacterKeepsANeverRenamedChatsTitleAndShowsItsNewNameUnderIt() = LiveLibrary.use { library ->
    runComposeUiTest {
      val chatId = runBlocking { library.startedChat() }
      library.renameCharacter(library.characterOf(chatId), "Ada Lovelace")
      library.restart()
      val shown = showChats(library)
      awaitText("Ada")
      onAllNodes(hasText("Ada Lovelace"), useUnmergedTree = true).assertCountEquals(0)

      runOnIdle { shown.navigator.push(ChatRoute(chatId), Destination.Chats) }
      awaitText("Ada Lovelace")
      val title = onNodeWithText("Ada", useUnmergedTree = true).getUnclippedBoundsInRoot()
      val name = onNodeWithText("Ada Lovelace", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertTrue(title.bottom <= name.top, "the new name $name sits under the title $title")
    }
  }
}
