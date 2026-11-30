package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_deleted_box
import dev.marzahn.gloriana.ui.resources.chat_back
import dev.marzahn.gloriana.ui.resources.chat_deleted_character_name
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.composer_stop
import dev.marzahn.gloriana.ui.resources.message_image
import dev.marzahn.gloriana.ui.resources.no_connection_box
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.unfinished_stopped
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertReadsWholeQuote
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.testing.quotingErrors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ChatScreenTest {
  private val phone = 400.dp
  private val characterId = Uuid.random()
  private val connectionId = Uuid.random()

  private fun page(
    messages: List<ShownMessage> = emptyList(),
    connection: Uuid? = connectionId,
    speaker: ChatSpeaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
    writing: Boolean = false,
  ) = ChatPage(
    chat = Chat(Uuid.random(), "Ada", listOf(characterId), Uuid.random(), Uuid.random(), connection),
    speaker = speaker,
    connection = null,
    messages = messages,
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = writing,
    backgroundRefused = false,
  )

  private class Recorded {
    var sent = 0
    var stopped = 0
    var retried = 0
  }

  private fun actions(recorded: Recorded = Recorded()) = ChatScreenActions(
    header = HeaderActions({}, { _, _ -> }),
    messages = MessageActions(onRetry = { recorded.retried++ }, onOpenConnection = {}),
    composer = ComposerActions(onSend = { recorded.sent++ }, onStop = { recorded.stopped++ }),
    notes = NoteActions({}, {}, {}, {}),
    panel = { PanelActions({}, {}, { _, _ -> }, {}, {}, {}) },
    asks = AskActions({}, {}, {}, {}, {}),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.show(
    page: ChatPage,
    draft: String = "",
    recorded: Recorded = Recorded(),
    width: Dp = phone,
  ) {
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null)
    val field = TextFieldState(draft)
    setContent {
      Box(Modifier.size(width, 800.dp)) {
        GlorianaTheme(WidthClass.of(width)) { Content(ui, field, recorded) }
      }
    }
  }

  @Composable
  private fun Content(ui: ChatUi, draft: TextFieldState, recorded: Recorded) {
    val closed = PanelPlace(standingOpen = false, modalOpen = false, picking = null)
    ChatContent(ui, draft, closed, actions(recorded), rememberChatTimes())
  }

  private fun text(resource: org.jetbrains.compose.resources.StringResource) = runBlocking { getString(resource) }

  @Test
  fun `a typed message sends`() = runComposeUiTest {
    val recorded = Recorded()
    show(page(), draft = "Hello there", recorded = recorded)
    onNodeWithContentDescription(text(Res.string.composer_send)).performClick()
    assertEquals(1, recorded.sent)
  }

  @Test
  fun `while a reply is written the reply streams with a cursor and Stop stops it`() = runComposeUiTest {
    val recorded = Recorded()
    val writing = ShownMessage(Uuid.random(), byUser = false, text = "Once upon", look = MessageLook.Writing)
    show(page(listOf(writing), writing = true), recorded = recorded)
    onNodeWithText("Once upon", substring = true, useUnmergedTree = true).assertExists()
    onNodeWithContentDescription(text(Res.string.composer_stop)).performClick()
    assertEquals(1, recorded.stopped)
  }

  @Test
  fun `a stopped reply says so and offers Retry`() = runComposeUiTest {
    val recorded = Recorded()
    val stopped = ShownMessage(Uuid.random(), false, "Once upon", MessageLook.Unfinished(UnfinishedWhy.Stopped))
    show(page(listOf(stopped)), recorded = recorded)
    onNodeWithText(text(Res.string.unfinished_stopped)).assertExists()
    onNodeWithText(text(Res.string.retry)).performClick()
    assertEquals(1, recorded.retried)
  }

  @Test
  fun `every error quoting the host's reply exposes the whole quote, masked key included, to screen readers`() =
    quotingErrors.forEach { error ->
      runComposeUiTest {
        val failure = ReplyFailure.Host(error)
        show(page(listOf(ShownMessage(Uuid.random(), false, "", MessageLook.Failed(failure)))))

        assertReadsWholeQuote()
      }
    }

  @Test
  fun `the header's back arrow and panel toggle draw on the gutter`() = runComposeUiTest {
    show(page())
    val gutter = 16.dp
    assertOn(gutter, inkOf(text(Res.string.chat_back)).start, "back arrow")
    assertOn(phone - gutter, inkOf(text(Res.string.chat_settings)).end, "panel toggle")
  }

  @Test
  fun `the header names only the Character, with no Connection or model`() = runComposeUiTest {
    val fields = ConnectionFields("Home box", ApiFormat.OpenAiChatCompletions, "https://example.com/v1", "small-7b")
    show(page().copy(connection = Connection(connectionId, fields, key = null, headers = emptyList())))
    onNodeWithText("Ada").assertExists()
    onNodeWithText("Home box", substring = true).assertDoesNotExist()
    onNodeWithText("small-7b", substring = true).assertDoesNotExist()
  }

  @Test
  fun `a chat with no Connection says nothing is sent yet`() = runComposeUiTest {
    show(page(connection = null))
    onNodeWithText(text(Res.string.no_connection_box)).assertExists()
  }

  @Test
  fun `a kept chat whose Character was deleted can't go on`() = runComposeUiTest {
    show(page(characterReplies, speaker = ChatSpeaker.Deleted))
    onNodeWithText(text(Res.string.character_deleted_box)).assertExists()
    onNodeWithContentDescription(text(Res.string.composer_send)).assertDoesNotExist()
    onNodeWithText(text(Res.string.retry)).assertDoesNotExist()
  }

  private val characterReplies = listOf(
    ShownMessage(Uuid.random(), byUser = false, text = "Good evening.", look = MessageLook.Complete),
    ShownMessage(Uuid.random(), byUser = true, text = "Hello.", look = MessageLook.Complete),
    ShownMessage(Uuid.random(), byUser = false, text = "", look = MessageLook.Failed(failure = null)),
  )

  @Test
  fun `the Character's bubbles carry no name, a failed reply's included, only the header names it`() =
    runComposeUiTest {
      show(page(characterReplies))
      onNodeWithText("Good evening.", useUnmergedTree = true).assertExists()
      onAllNodesWithText("Ada", useUnmergedTree = true).assertCountEquals(1)
    }

  @Test
  fun `a screen reader hears each bubble's speaker before its text`() = runComposeUiTest {
    show(page(characterReplies))
    onNodeWithContentDescription("Ada: Good evening.").assertExists()
    onNodeWithContentDescription("You: Hello.").assertExists()
  }

  @Test
  fun `a screen reader hears an image-only bubble's images, by alt text or as an image`() = LiveLibrary.use { library ->
    runComposeUiTest {
      val images = "![](https://example.com/a.png)\n\n![A lantern](https://example.com/b.png)"
      val bubble = ShownMessage(Uuid.random(), byUser = false, text = images, look = MessageLook.Complete)
      val ui = ChatUi(ChatPageState.Shown(page(listOf(bubble))), note = null, ask = null)
      setContent {
        library.Show {
          Box(Modifier.size(phone, 800.dp)) {
            GlorianaTheme(WidthClass.of(phone)) { Content(ui, TextFieldState(), Recorded()) }
          }
        }
      }
      onNodeWithContentDescription("Ada: ${text(Res.string.message_image)} A lantern").assertExists()
    }
  }

  @Test
  fun `a deleted Character's bubbles carry no name, and a screen reader hears Deleted Character`() =
    runComposeUiTest {
      show(page(characterReplies, speaker = ChatSpeaker.Deleted))
      val deleted = text(Res.string.chat_deleted_character_name)
      onNodeWithText(deleted, useUnmergedTree = true).assertDoesNotExist()
      onNodeWithContentDescription("$deleted: Good evening.").assertExists()
    }

  @Test
  fun `a reply that ends in an error scrolls until its Retry is fully in view`() = runComposeUiTest {
    val earlier = List(12) { ShownMessage(Uuid.random(), it % 2 == 0, "Line $it. ".repeat(12), MessageLook.Complete) }
    val reply = Uuid.random()
    val writing = ShownMessage(reply, byUser = false, text = "Once upon", look = MessageLook.Writing)
    var ui by mutableStateOf(ChatUi(ChatPageState.Shown(page(earlier + writing, writing = true)), null, null))
    setContent {
      Box(Modifier.size(phone, 800.dp)) {
        GlorianaTheme(WidthClass.of(phone)) { Content(ui, TextFieldState(), Recorded()) }
      }
    }
    waitForIdle()

    val failed = writing.copy(look = MessageLook.Failed(failure = null))
    ui = ChatUi(ChatPageState.Shown(page(earlier + failed)), null, null)
    waitForIdle()

    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val retry = onNodeWithText(text(Res.string.retry)).getBoundsInRoot()
    assertTrue(retry.top >= list.top && retry.bottom <= list.bottom, "Retry at $retry, messages at $list")
  }
}
