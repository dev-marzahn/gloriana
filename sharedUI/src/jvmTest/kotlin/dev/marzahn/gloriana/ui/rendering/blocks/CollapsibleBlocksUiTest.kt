package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.AskActions
import dev.marzahn.gloriana.ui.chats.BubbleActions
import dev.marzahn.gloriana.ui.chats.ChatContent
import dev.marzahn.gloriana.ui.chats.ChatDisplayState
import dev.marzahn.gloriana.ui.chats.ChatIntent
import dev.marzahn.gloriana.ui.chats.ChatPage
import dev.marzahn.gloriana.ui.chats.ChatPageState
import dev.marzahn.gloriana.ui.chats.ChatScreenActions
import dev.marzahn.gloriana.ui.chats.ChatSpeaker
import dev.marzahn.gloriana.ui.chats.ChatSummaryUi
import dev.marzahn.gloriana.ui.chats.ChatUi
import dev.marzahn.gloriana.ui.chats.ChatViewModel
import dev.marzahn.gloriana.ui.chats.ChoiceLists
import dev.marzahn.gloriana.ui.chats.ComposerActions
import dev.marzahn.gloriana.ui.chats.ComposerInput
import dev.marzahn.gloriana.ui.chats.HeaderActions
import dev.marzahn.gloriana.ui.chats.KeptLogs
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.chats.MessageLook
import dev.marzahn.gloriana.ui.chats.MessageWorkUi
import dev.marzahn.gloriana.ui.chats.NoteActions
import dev.marzahn.gloriana.ui.chats.PanelPlace
import dev.marzahn.gloriana.ui.chats.ShownMessage
import dev.marzahn.gloriana.ui.chats.ShownSwipe
import dev.marzahn.gloriana.ui.chats.SummaryNoteActions
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.chats.testPanelActions
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.reasoning_streaming
import dev.marzahn.gloriana.ui.resources.reasoning_title
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class CollapsibleBlocksUiTest {
  private val characterId = Uuid.random()
  private val connectionId = Uuid.random()

  @BeforeTest
  fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun resetMainDispatcher() = Dispatchers.resetMain()

  private fun message(
    text: String,
    reasoning: String = "",
    look: MessageLook = MessageLook.Complete,
  ) = ShownMessage(
    id = Uuid.random(),
    byUser = false,
    text = text,
    look = look,
    hidden = false,
    swipe = ShownSwipe(index = 0, count = 1),
    swipeControl = null,
    sideFailure = null,
    position = null,
    reasoning = reasoning,
  )

  private fun chatPage(chatId: Uuid, messages: List<ShownMessage>, blockStates: Map<BlockKind, Boolean>) = ChatPage(
    chat = Chat(chatId, "Ada", listOf(characterId), Uuid.random(), Uuid.random(), connectionId),
    speaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
    connection = null,
    messages = messages,
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = false,
    processHold = ProcessHold.Released,
    logs = KeptLogs.Known(emptySet()),
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = ChatSummaryUi.Empty,
    display = ChatDisplayState(blockStates = blockStates),
  )

  private fun actions(onSetBlockOpen: (BlockKind, Boolean) -> Unit) = ChatScreenActions(
    header = HeaderActions({}, { _, _ -> }),
    messages = BubbleActions({}, {}, {}, {}, {}, {}) { onSetBlockOpen(it.kind, it.open) },
    composer = ComposerActions({}, {}, {}, {}, {}, {}),
    notes = NoteActions({}, {}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {}), {}),
    panel = { testPanelActions() },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.showChat(
    chatId: Uuid,
    messagesProvider: () -> List<ShownMessage>,
    blockStatesProvider: () -> Map<BlockKind, Boolean>,
    onSetBlockOpen: (BlockKind, Boolean) -> Unit,
  ) {
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    setContent {
      val ui = ChatUi(
        ChatPageState.Shown(chatPage(chatId, messagesProvider(), blockStatesProvider())),
        note = null,
        ask = null,
        work = MessageWorkUi.Idle,
      )
      Box(Modifier.size(400.dp, 800.dp)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          ChatContent(
            ui,
            ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
            closed,
            actions(onSetBlockOpen),
            rememberChatTimes(),
          )
        }
      }
    }
  }

  @HeavyUi
  @Test
  fun `closing a reasoning block closes the next message and streaming shows Reasoning ellipsis`() = runComposeUiTest {
    val collapsed = runBlocking { getString(Res.string.details_collapsed) }
    val expanded = runBlocking { getString(Res.string.details_expanded) }
    val reasoningTitle = runBlocking { getString(Res.string.reasoning_title) }
    val reasoningStreaming = runBlocking { getString(Res.string.reasoning_streaming) }

    val chatId = Uuid.random()
    var states by mutableStateOf<Map<BlockKind, Boolean>>(emptyMap())
    var messages by mutableStateOf(
      listOf(
        message(text = "First reply", reasoning = "First thought"),
        message(text = "", reasoning = "Streaming thought", look = MessageLook.Writing),
      ),
    )

    showChat(
      chatId = chatId,
      messagesProvider = { messages },
      blockStatesProvider = { states },
      onSetBlockOpen = { kind, open -> states = states + (kind to open) },
    )
    waitForIdle()

    val completedButton =
      hasText(reasoningTitle) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    val streamingButton =
      hasText(reasoningStreaming) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    onNode(completedButton and hasStateDescription(collapsed)).assertExists()
    onNode(streamingButton and hasStateDescription(collapsed)).assertExists()
    onAllNodes(hasText("First thought")).assertCountEquals(0)
    onAllNodes(hasText("Streaming thought", substring = true)).assertCountEquals(0)

    onNode(completedButton).performClick()
    waitForIdle()

    onNode(completedButton and hasStateDescription(expanded)).assertExists()
    onNode(streamingButton and hasStateDescription(expanded)).assertExists()
    onNodeWithText("First thought").assertExists()
    onNodeWithText("Streaming thought", substring = true).assertExists()

    onNode(completedButton).performClick()
    waitForIdle()

    messages = messages + message(text = "Third reply", reasoning = "Third thought")
    waitForIdle()

    onAllNodes(hasText("First thought")).assertCountEquals(0)
    onAllNodes(hasText("Third thought")).assertCountEquals(0)
    onAllNodes(completedButton and hasStateDescription(collapsed)).assertCountEquals(2)
  }

  @HeavyUi
  @Test
  fun `two details with different summaries keep separate states across messages`() = runComposeUiTest {
    val chatId = Uuid.random()
    var states by mutableStateOf<Map<BlockKind, Boolean>>(emptyMap())
    var messages by mutableStateOf(
      listOf(
        message(
          text = "<details><summary>Clues</summary><p>Muddy boots</p></details>" +
            "<details><summary>Inventory</summary><p>Brass key</p></details>",
        ),
        message(
          text = "<details><summary>Clues</summary><p>Torn letter</p></details>" +
            "<details open><summary>Notes</summary><p>Watch the tide</p></details>",
        ),
      ),
    )

    showChat(
      chatId = chatId,
      messagesProvider = { messages },
      blockStatesProvider = { states },
      onSetBlockOpen = { kind, open -> states = states + (kind to open) },
    )
    waitForIdle()

    onAllNodes(hasText("Muddy boots"), useUnmergedTree = true).assertCountEquals(0)
    onAllNodes(hasText("Torn letter"), useUnmergedTree = true).assertCountEquals(0)
    onAllNodes(hasText("Brass key"), useUnmergedTree = true).assertCountEquals(0)
    onNodeWithText("Watch the tide", useUnmergedTree = true).assertExists()

    onAllNodes(hasText("Clues"), useUnmergedTree = true)[0].performClick()
    waitForIdle()

    onNodeWithText("Muddy boots", useUnmergedTree = true).assertExists()
    onNodeWithText("Torn letter", useUnmergedTree = true).assertExists()
    onAllNodes(hasText("Brass key"), useUnmergedTree = true).assertCountEquals(0)
    onNodeWithText("Watch the tide", useUnmergedTree = true).assertExists()

    onNodeWithText("Notes", useUnmergedTree = true).performClick()
    waitForIdle()

    messages = messages + message(
      text = "<details open><summary>Notes</summary><p>Closed despite open attr</p></details>",
    )
    waitForIdle()

    onAllNodes(hasText("Watch the tide"), useUnmergedTree = true).assertCountEquals(0)
    onAllNodes(hasText("Closed despite open attr"), useUnmergedTree = true).assertCountEquals(0)
    onNodeWithText("Muddy boots", useUnmergedTree = true).assertExists()
  }

  @HeavyUi
  @Test
  fun `standalone message body shares in-memory block state across details with the same summary`() =
    runComposeUiTest {
      val rendered = MessagePipeline.renderStandalone(
        "<details><summary>Clues</summary><p>First clue</p></details>" +
          "<details><summary>Clues</summary><p>Second clue</p></details>",
      )
      setContent {
        GlorianaTheme(WidthClass.of(400.dp)) {
          Box(Modifier.size(360.dp, 400.dp)) {
            MessageBody(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
            )
          }
        }
      }

      onAllNodes(hasText("First clue")).assertCountEquals(0)
      onAllNodes(hasText("Second clue")).assertCountEquals(0)

      onAllNodes(hasText("Clues"))[0].performClick()
      waitForIdle()

      onNodeWithText("First clue").assertExists()
      onNodeWithText("Second clue").assertExists()
    }

  @Test
  fun `chat view model persists block states per chat and isolates another chat`() = LiveLibrary.use { library ->
    runBlocking {
      val firstChatId = library.startedChat()
      val secondChatId = library.startedChat()
      val blockStates = library.koin.get<BlockStateRepository>()
      val chats = library.koin.get<ChatRepository>()
      assertEquals(2, chats.chats().first().size)

      val vm = library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
      val collector = launch(Dispatchers.Main) { vm.ui.collect {} }
      try {
        withContext(Dispatchers.Main) { vm.show(firstChatId) }
        withTimeout(WAIT_MILLIS) { vm.ui.first { it.state.page?.chat?.id == firstChatId } }

        withContext(Dispatchers.Main) { vm.on(ChatIntent.SetBlockOpen(BlockKind.Reasoning, open = true)) }
        val opened = withTimeout(WAIT_MILLIS) {
          vm.ui.first { it.state.page?.display?.blockStates?.get(BlockKind.Reasoning) == true }
        }
        assertEquals(true, opened.state.page?.display?.blockStates?.get(BlockKind.Reasoning))
        assertEquals(true, blockStates.isOpen(firstChatId, BlockKind.Reasoning))
        assertNull(blockStates.isOpen(secondChatId, BlockKind.Reasoning))

        withContext(Dispatchers.Main) { vm.show(secondChatId) }
        val other = withTimeout(WAIT_MILLIS) { vm.ui.first { it.state.page?.chat?.id == secondChatId } }
        assertNull(other.state.page?.display?.blockStates?.get(BlockKind.Reasoning))

        withContext(Dispatchers.Main) { vm.on(ChatIntent.SetBlockOpen(BlockKind.Reasoning, open = false)) }
        withTimeout(WAIT_MILLIS) {
          vm.ui.first { it.state.page?.display?.blockStates?.get(BlockKind.Reasoning) == false }
        }
        assertEquals(false, blockStates.isOpen(secondChatId, BlockKind.Reasoning))
        assertEquals(true, blockStates.isOpen(firstChatId, BlockKind.Reasoning))
      } finally {
        collector.cancel()
        coroutineContext.cancelChildren()
      }
    }
  }
}
