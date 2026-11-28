package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.character_deleted_box
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.composer_stop
import dev.marzahn.gloriana.ui.resources.no_connection_box
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.unfinished_stopped
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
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
    header = HeaderActions({}, {}, { _, _ -> }),
    messages = MessageActions(onRetry = { recorded.retried++ }, onOpenConnection = {}),
    composer = ComposerActions(onSend = { recorded.sent++ }, onStop = { recorded.stopped++ }),
    notes = NoteActions({}, {}, {}, {}),
    panel = { PanelActions({}, {}, { _, _ -> }, {}, {}) },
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
    onNodeWithText("Once upon", substring = true).assertExists()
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
  fun `a chat with no Connection says nothing is sent yet`() = runComposeUiTest {
    show(page(connection = null))
    onNodeWithText(text(Res.string.no_connection_box)).assertExists()
  }

  @Test
  fun `a kept chat whose Character was deleted can't go on`() = runComposeUiTest {
    show(page(speaker = ChatSpeaker.Deleted))
    onNodeWithText(text(Res.string.character_deleted_box)).assertExists()
    onNodeWithContentDescription(text(Res.string.composer_send)).assertDoesNotExist()
  }
}
