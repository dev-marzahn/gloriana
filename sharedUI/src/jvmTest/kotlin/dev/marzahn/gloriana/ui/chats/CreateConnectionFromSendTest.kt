package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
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
import dev.marzahn.gloriana.ui.resources.field_base_url
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.format_openai_chat_completions
import dev.marzahn.gloriana.ui.resources.model_placeholder
import dev.marzahn.gloriana.ui.resources.pick_api_format
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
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
  private fun text(resource: StringResource): String = runBlocking { getString(resource) }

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

  private fun ComposeUiTest.tap(text: String, inScroll: Boolean = true) {
    val node = hasText(text) and hasClickAction()
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
    val found = onAllNodes(node).onFirst()
    if (inScroll) found.performScrollTo()
    found.performClick()
  }

  private fun ComposeUiTest.field(showing: String): SemanticsNodeInteraction {
    val node = hasSetTextAction() and (hasText(showing) or hasAnyDescendant(hasText(showing)))
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
    return onAllNodes(node).onFirst().performScrollTo()
  }

  private fun ComposeUiTest.fieldUnder(label: String): SemanticsNodeInteraction {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
    val labelBottom = onAllNodes(hasText(label)).onFirst().fetchSemanticsNode().boundsInRoot.bottom
    val editable = SemanticsMatcher.expectValue(SemanticsProperties.IsEditable, true)
    val below = onAllNodes(editable).fetchSemanticsNodes()
      .filter { it.boundsInRoot.top >= labelBottom }
      .minBy { it.boundsInRoot.top }
    return onNode(editable and SemanticsMatcher("node ${below.id}") { it.id == below.id })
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
      val send = hasContentDescription(text(Res.string.composer_send))
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(send).fetchSemanticsNodes().isNotEmpty() }
      onAllNodes(send).onFirst().performClick()

      tap(text(Res.string.create_connection), inScroll = false)
      fieldUnder(text(Res.string.field_name)).performTextReplacement("Local")
      tap(text(Res.string.pick_api_format))
      tap(text(Res.string.format_openai_chat_completions))
      fieldUnder(text(Res.string.field_base_url)).performTextReplacement(UNREACHABLE)
      field(text(Res.string.model_placeholder)).performTextReplacement("example/model")
      tap(text(Res.string.save), inScroll = false)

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
