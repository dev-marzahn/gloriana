package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.di.uiModule
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.rendering.pipeline.DisplayRegex
import dev.marzahn.gloriana.ui.rendering.pipeline.DisplayRegexResult
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrides
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class ChatMessageRenderingTest {
  private val characterId = Uuid.random()
  private val connectionId = Uuid.random()

  private fun chatPage(messages: List<ShownMessage>) = ChatPage(
    chat = Chat(Uuid.random(), "Ada", listOf(characterId), Uuid.random(), Uuid.random(), connectionId),
    speaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
    connection = null,
    messages = messages,
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = false,
    backgroundRefused = false,
    logs = KeptLogs.Known(emptySet()),
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = ChatSummaryUi.Empty,
  )

  private fun idleActions() = ChatScreenActions(
    header = HeaderActions({}, { _, _ -> }),
    messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
    composer = ComposerActions({}, {}, {}, {}, {}),
    notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
    panel = { PanelActions({}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.showChat(
    messages: List<ShownMessage>,
    rendering: MessageRendering = MessageRendering(),
  ) {
    val ui = ChatUi(ChatPageState.Shown(chatPage(messages)), note = null, ask = null, work = MessageWorkUi.Idle)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    setContent {
      Box(Modifier.size(400.dp, 800.dp)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          ChatContent(
            ui,
            ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
            closed,
            idleActions(),
            rememberChatTimes(),
            rendering = rendering,
          )
        }
      }
    }
  }

  @Test
  fun `a task-list message reads Done and Not done and strips raw markup for a screen reader`() = runComposeUiTest {
    val taskMessage = shownMessage(
      Uuid.random(),
      byUser = false,
      text = "**Harbour**\n\n- [x] Stamp the pass\n- [ ] Pay the ferryman",
      look = MessageLook.Complete,
    )
    showChat(listOf(taskMessage))

    val node = onNode(hasContentDescription("Done Stamp the pass", substring = true))
    node.assertExists()
    val description = node.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
    assertTrue(description.contains("Not done Pay the ferryman"), "missing Not done in: $description")
    assertTrue(description.contains("Harbour"), "missing Harbour in: $description")
    assertTrue(!description.contains("[x]") && !description.contains("**"), "raw markup leaked: $description")
  }

  @Test
  fun `chat messages route through MessagePipeline for display regex`() = runComposeUiTest {
    val pipeline = MessagePipeline(
      displayRegex = DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text.replace("OLD", "NEW")) },
    )
    val msg = shownMessage(Uuid.random(), byUser = false, text = "Marker OLD here", look = MessageLook.Complete)
    showChat(listOf(msg), rendering = MessageRendering(pipeline = pipeline, debuggable = false))
    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText("Marker NEW here"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText("Marker NEW here", useUnmergedTree = true).assertExists()
  }

  @Test
  fun `streaming keeps the previous render while the next chunk renders instead of flashing raw markup`() =
    runComposeUiTest {
      val secondChunkGate = CompletableDeferred<Unit>()
      val pipeline = MessagePipeline(
        displayRegex = DisplayRegex { swipe, _ ->
          if ("more" in swipe.text) secondChunkGate.await()
          DisplayRegexResult.Applied(swipe.text)
        },
        dispatcher = Dispatchers.Unconfined,
      )
      val id = Uuid.random()
      var currentMessage by mutableStateOf(
        shownMessage(id, byUser = false, text = "**Bold** first", look = MessageLook.Writing),
      )
      setContent {
        val ui = ChatUi(ChatPageState.Shown(chatPage(listOf(currentMessage))), null, null, MessageWorkUi.Idle)
        val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            ChatContent(
              ui,
              ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
              closed,
              idleActions(),
              rememberChatTimes(),
              rendering = MessageRendering(pipeline = pipeline, debuggable = false),
            )
          }
        }
      }
      waitForIdle()
      onNodeWithText("Bold first", substring = true, useUnmergedTree = true).assertExists()

      currentMessage = currentMessage.copy(text = "**Bold** first and *more*")
      waitForIdle()

      onNodeWithText("Bold first", substring = true, useUnmergedTree = true).assertExists()
      onAllNodes(hasText("**Bold**", substring = true), useUnmergedTree = true).assertCountEquals(0)

      secondChunkGate.complete(Unit)
      waitForIdle()
      onNodeWithText("Bold first and more", substring = true, useUnmergedTree = true).assertExists()
    }

  @Test
  fun `an edited or swiped message never draws or speaks the previous render while re-rendering`() =
    runComposeUiTest {
      val editGate = CompletableDeferred<Unit>()
      val pipeline = MessagePipeline(
        displayRegex = DisplayRegex { swipe, _ ->
          if ("New" in swipe.text) editGate.await()
          DisplayRegexResult.Applied(swipe.text)
        },
        dispatcher = Dispatchers.Unconfined,
      )
      val id = Uuid.random()
      var currentMessage by mutableStateOf(
        shownMessage(id, byUser = false, text = "**Old** text", look = MessageLook.Complete),
      )
      setContent {
        val ui = ChatUi(ChatPageState.Shown(chatPage(listOf(currentMessage))), null, null, MessageWorkUi.Idle)
        val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            ChatContent(
              ui,
              ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
              closed,
              idleActions(),
              rememberChatTimes(),
              rendering = MessageRendering(pipeline = pipeline, debuggable = false),
            )
          }
        }
      }
      waitForIdle()
      onNodeWithText("Old text", useUnmergedTree = true).assertExists()

      currentMessage = currentMessage.copy(text = "**New** text")
      waitForIdle()

      onAllNodes(hasText("Old text", substring = true), useUnmergedTree = true).assertCountEquals(0)
      onAllNodes(hasContentDescription("Old text", substring = true)).assertCountEquals(0)
      onNodeWithText("**New** text", useUnmergedTree = true).assertExists()

      editGate.complete(Unit)
      waitForIdle()
      onNodeWithText("New text", useUnmergedTree = true).assertExists()
      onNode(hasContentDescription("New text", substring = true)).assertExists()
    }

  @Test
  fun `the Koin-built MessagePipeline uses the bound DisplayRegex`() {
    val app = koinApplication {
      allowOverride(true)
      modules(
        uiModule,
        module {
          single<DisplayRegex> {
            DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text.replace("BEFORE", "AFTER")) }
          }
          single<TierOverrides> { TierOverrides.None }
        },
      )
    }
    try {
      val pipeline = app.koin.get<MessagePipeline>()
      val chat = chatPage(emptyList()).chat
      val swipe = MessageSwipe(messageId = Uuid.random(), swipeIndex = 0, text = "Hello BEFORE")
      val rendered = assertIs<RenderedMessage.Rendered>(runBlocking { pipeline.render(swipe, chat) })
      assertTrue("Hello AFTER" in rendered.html, "expected bound DisplayRegex to run, got: ${rendered.html}")
    } finally {
      app.close()
    }
  }
}
