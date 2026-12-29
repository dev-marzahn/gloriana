package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.field_api_format
import dev.marzahn.gloriana.ui.resources.field_base_url
import dev.marzahn.gloriana.ui.resources.field_model
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.format_openai_chat_completions
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapScrolled
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.waitFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class CreateConnectionFromSendTest {
  private fun LiveLibrary.chatWithNoConnection(): Uuid = runBlocking {
    val chats = koin.get<ChatRepository>()
    val defaults = chats.newChatDefaults()
    val persona = checkNotNull(defaults.personaId)
    val chat = NewChat(importedCharacter("Ada"), persona, checkNotNull(defaults.presetId), connectionId = null)
    assertIs<StartChatResult.Started>(chats.start(chat)).chatId
  }

  private fun ComposeUiTest.showChat(library: LiveLibrary, id: Uuid): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
      }
    }
    runOnIdle {
      navigator.select(Destination.Chats)
      navigator.push(ChatRoute(id), Destination.Chats)
    }
    return navigator
  }

  private fun ComposeUiTest.field(label: StringResource): SemanticsNodeInteraction {
    val showing = hasText(text(label))
    val node = hasSetTextAction() and (showing or hasAnyDescendant(showing))
    waitFor(node)
    return onAllNodes(node).onFirst().performScrollTo()
  }

  private fun LiveLibrary.chatConnection(id: Uuid): Uuid? =
    runBlocking { koin.get<ChatRepository>().chat(id).first()?.connectionId }

  private fun LiveLibrary.sentByUser(id: Uuid): List<String> = runBlocking {
    val page = koin.get<ChatPageSource>().of(id).first { it is ChatPageState.Shown }
    assertIs<ChatPageState.Shown>(page).page.messages.filter { it.byUser }.map { it.text }
  }

  @Test
  fun savingAConnectionCreatedFromSendReturnsToTheChatPutsItThereAndSends() = runComposeUiTest {
    LiveLibrary.use { library ->
      val id = library.chatWithNoConnection()
      val navigator = showChat(library, id)
      runOnIdle { library.koin.get<ChatDrafts>().field(id).setTextAndPlaceCursorAtEnd("Hi") }
      tap(hasContentDescription(text(Res.string.composer_send)) and isEnabled())

      tap(Res.string.create_connection)
      field(Res.string.field_name).performTextReplacement("Local")
      tapScrolled(Res.string.field_api_format)
      tapScrolled(Res.string.format_openai_chat_completions)
      field(Res.string.field_base_url).performTextReplacement(UNREACHABLE)
      field(Res.string.field_model).performTextReplacement("example/model")
      tap(Res.string.save)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isNotEmpty() }
      val made = library.connections().single().id
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.chatConnection(id) == made }
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.sentByUser(id) == listOf("Hi") }
      waitForIdle()
      assertEquals(Destination.Chats, navigator.current)
      assertEquals(ChatRoute(id), navigator.stack(Destination.Chats).last())
      assertEquals(listOf(Destination.Settings.root), navigator.stack(Destination.Settings))
    }
  }
}
