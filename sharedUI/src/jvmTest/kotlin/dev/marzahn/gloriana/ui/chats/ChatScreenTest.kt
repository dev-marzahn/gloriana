package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.character_deleted_box
import dev.marzahn.gloriana.ui.resources.chat_back
import dev.marzahn.gloriana.ui.resources.chat_deleted_character_name
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.composer_hint_send
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.composer_stop
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.host_said_closed
import dev.marzahn.gloriana.ui.resources.jump_to_latest
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_image
import dev.marzahn.gloriana.ui.resources.message_more
import dev.marzahn.gloriana.ui.resources.no_connection_box
import dev.marzahn.gloriana.ui.resources.reply_writing
import dev.marzahn.gloriana.ui.resources.reply_to_message
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.shortcut_insert_macro
import dev.marzahn.gloriana.ui.resources.swipe_count_spoken
import dev.marzahn.gloriana.ui.resources.unfinished_stopped
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.QUOTED_BODY
import dev.marzahn.gloriana.ui.testing.QUOTED_MESSAGE
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.testing.quotingErrors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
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
    title: String = "Ada",
    logs: KeptLogs = KeptLogs.Known(emptySet()),
  ) = ChatPage(
    chat = Chat(Uuid.random(), title, listOf(characterId), Uuid.random(), Uuid.random(), connection),
    speaker = speaker,
    connection = null,
    messages = messages,
    choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
    writing = writing,
    backgroundRefused = false,
    logs = logs,
    impersonation = null,
    lorebooks = ChatLorebooks.None,
    summary = ChatSummaryUi.Empty,
  )

  private class Recorded {
    var sent = 0
    var stopped = 0
    var retried = 0
    val openedLogs = mutableListOf<Uuid>()
  }

  private fun actions(recorded: Recorded = Recorded()) = ChatScreenActions(
    header = HeaderActions({}, { _, _ -> }),
    messages = BubbleActions(
      onRetry = { recorded.retried++ },
      onOpenConnection = {},
      on = {},
      onOpenLog = { recorded.openedLogs += it },
      onOpenSummary = {},
    ),
    composer = ComposerActions(
      onSend = { recorded.sent++ },
      onStop = { recorded.stopped++ },
      onAddShortcuts = {},
      onImpersonate = {},
      beforeInsert = { it() },
    ),
    notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
    panel = { PanelActions({}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}) },
    asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}),
    onRetryLoading = {},
  )

  private fun ComposeUiTest.show(
    page: ChatPage,
    draft: String = "",
    recorded: Recorded = Recorded(),
    width: Dp = phone,
  ) {
    val ui = ChatUi(ChatPageState.Shown(page), note = null, ask = null, work = MessageWorkUi.Idle)
    val field = TextFieldState(draft)
    setContent {
      Box(Modifier.size(width, 800.dp)) {
        GlorianaTheme(WidthClass.of(width)) { Content(ui, field, recorded) }
      }
    }
  }

  @Composable
  private fun Content(ui: ChatUi, draft: TextFieldState, recorded: Recorded) {
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    ChatContent(ui, ComposerInput(draft, emptyList(), emptyFlow()), closed, actions(recorded), rememberChatTimes())
  }

  private fun text(resource: org.jetbrains.compose.resources.StringResource) = runBlocking { getString(resource) }

  private val longChat = List(12) {
    shownMessage(Uuid.random(), it % 2 == 0, "Line $it. ".repeat(12), MessageLook.Complete)
  }

  private class ResizableChat(messages: List<ShownMessage>) {
    var height by mutableStateOf(800.dp)
    var messages by mutableStateOf(messages)
  }

  private fun ComposeUiTest.showResizable(chat: ResizableChat, draft: TextFieldState = TextFieldState()) {
    setContent {
      val ui = ChatUi(ChatPageState.Shown(page(chat.messages)), note = null, ask = null, work = MessageWorkUi.Idle)
      Box(Modifier.size(phone, chat.height)) {
        GlorianaTheme(WidthClass.of(phone)) { Content(ui, draft, Recorded()) }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.assertFullyShown(message: ShownMessage) {
    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val shown = onNodeWithText(message.text.trim(), substring = true, useUnmergedTree = true).getBoundsInRoot()
    assertTrue(shown.top >= list.top && shown.bottom <= list.bottom, "${message.text} at $shown, messages at $list")
  }

  private fun ComposeUiTest.assertScrolledBack() {
    onNodeWithText(longChat.last().text.trim(), substring = true, useUnmergedTree = true).assertDoesNotExist()
    onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertExists()
  }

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
    val writing = shownMessage(Uuid.random(), byUser = false, text = "Once upon", look = MessageLook.Writing)
    show(page(listOf(writing), writing = true), recorded = recorded)
    onNodeWithText("Once upon", substring = true, useUnmergedTree = true).assertExists()
    onNodeWithContentDescription(text(Res.string.composer_stop)).performClick()
    assertEquals(1, recorded.stopped)
  }

  @Test
  fun `a screen reader hears a reply being written as Writing a reply, before and after its first text`() =
    runComposeUiTest {
      val writing = text(Res.string.reply_writing)
      val chat = ResizableChat(listOf(shownMessage(Uuid.random(), false, "", MessageLook.Writing)))
      showResizable(chat)
      onNode(spokenAs("Ada", state = writing)).assertExists()
      chat.messages = listOf(chat.messages.single().copy(text = "Once upon"))
      waitForIdle()
      onNode(spokenAs("Ada: Once upon", state = writing)).assertExists()
      chat.messages = listOf(chat.messages.single().copy(look = MessageLook.Complete))
      waitForIdle()
      onNode(spokenAs("Ada: Once upon", state = null)).assertExists()
    }

  private fun spokenAs(words: String, state: String?) =
    SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(words)) and
      SemanticsMatcher("state $state") { it.config.getOrNull(SemanticsProperties.StateDescription) == state }

  @Test
  fun `a stopped reply says so and offers Retry`() = runComposeUiTest {
    val recorded = Recorded()
    val stopped = shownMessage(Uuid.random(), false, "Once upon", MessageLook.Unfinished(UnfinishedWhy.Stopped))
    show(page(listOf(stopped)), recorded = recorded)
    onNodeWithText(text(Res.string.unfinished_stopped)).assertExists()
    onNodeWithText(text(Res.string.retry)).performClick()
    assertEquals(1, recorded.retried)
  }

  private fun failedWith(error: ModelApiError, logId: Uuid? = null) =
    shownMessage(Uuid.random(), false, "", MessageLook.Failed(ReplyFailure.Host(error), logId))

  private fun said(message: String) = runBlocking { getString(Res.string.host_said, message) }

  private fun saidClosed(message: String) = runBlocking { getString(Res.string.host_said_closed, message) }

  @Test
  fun `every error quoting a JSON reply says the host's message, masked key included, and never the body`() =
    quotingErrors.forEach { error ->
      runComposeUiTest {
        show(page(listOf(failedWith(error))))

        onNodeWithText(saidClosed(QUOTED_MESSAGE)).assertExists()
        onNodeWithText("invalid_api_key", substring = true).assertDoesNotExist()
      }
    }

  @Test
  fun `a short plain-text error is said with its white space folded`() = runComposeUiTest {
    show(page(listOf(failedWith(ModelApiError.HostError(503, "Model is\n  overloaded,\ttry later")))))
    onNodeWithText(said("Model is overloaded, try later")).assertExists()
  }

  @Test
  fun `a message ending in its own punctuation gets no added full stop`() =
    listOf("Not on this path.", "Slow down!", "Is the model loaded?", "Try later…").forEach { message ->
      runComposeUiTest {
        show(page(listOf(failedWith(ModelApiError.HostError(503, message)))))
        onNodeWithText(saidClosed(message)).assertExists()
        onNodeWithText(said(message)).assertDoesNotExist()
      }
    }

  @Test
  fun `an HTML error page gives no It said line`() = runComposeUiTest {
    val page = "<html><body><h1>502 Bad Gateway</h1></body></html>"
    show(page(listOf(failedWith(ModelApiError.HostError(502, page)))))
    onNodeWithText("It said", substring = true).assertDoesNotExist()
    onNodeWithText("Bad Gateway", substring = true).assertDoesNotExist()
  }

  @Test
  fun `See the log opens the failed request's log while the chat keeps it`() = runComposeUiTest {
    val recorded = Recorded()
    val logId = Uuid.random()
    val failed = failedWith(ModelApiError.HostError(500, QUOTED_BODY), logId)
    show(page(listOf(failed), logs = KeptLogs.Known(setOf(logId))), recorded = recorded)
    onNodeWithText(text(Res.string.see_the_log)).performClick()
    assertEquals(listOf(logId), recorded.openedLogs)
  }

  @Test
  fun `a failure whose log is no longer kept offers no See the log`() = runComposeUiTest {
    show(page(listOf(failedWith(ModelApiError.HostError(500, QUOTED_BODY), Uuid.random()))))
    onNodeWithText(text(Res.string.see_the_log)).assertDoesNotExist()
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
  fun `a renamed chat's header shows its title with the Character's name under it`() = runComposeUiTest {
    show(page(title = "A walk with Ada"))
    val title = onNodeWithText("A walk with Ada", useUnmergedTree = true).getUnclippedBoundsInRoot()
    val name = onNodeWithText("Ada", useUnmergedTree = true).getUnclippedBoundsInRoot()
    assertTrue(title.bottom <= name.top, "the name $name sits under the title $title")
  }

  @Test
  fun `a chat titled with the Character's name shows it once`() = runComposeUiTest {
    show(page())
    onAllNodesWithText("Ada", useUnmergedTree = true).assertCountEquals(1)
  }

  @Test
  fun `a renamed kept chat's header shows its title over Character deleted`() = runComposeUiTest {
    show(page(title = "A walk with Ada", speaker = ChatSpeaker.Deleted))
    onNodeWithText("A walk with Ada", useUnmergedTree = true).assertExists()
    onNodeWithText(text(Res.string.chat_character_deleted), useUnmergedTree = true).assertExists()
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

  @Test
  fun `a kept chat whose Character was deleted offers no Reply to the user's last message`() = runComposeUiTest {
    show(page(characterReplies.dropLast(1), speaker = ChatSpeaker.Deleted))
    onNodeWithText(text(Res.string.reply_to_message)).assertDoesNotExist()
  }

  private val characterReplies = listOf(
    shownMessage(Uuid.random(), byUser = false, text = "Good evening.", look = MessageLook.Complete),
    shownMessage(Uuid.random(), byUser = true, text = "Hello.", look = MessageLook.Complete),
    shownMessage(Uuid.random(), byUser = false, text = "", look = MessageLook.Failed(failure = null, logId = null)),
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
      val bubble = shownMessage(Uuid.random(), byUser = false, text = images, look = MessageLook.Complete)
      val ui = ChatUi(ChatPageState.Shown(page(listOf(bubble))), note = null, ask = null, work = MessageWorkUi.Idle)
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
    val earlier = List(12) { shownMessage(Uuid.random(), it % 2 == 0, "Line $it. ".repeat(12), MessageLook.Complete) }
    val reply = Uuid.random()
    val writing = shownMessage(reply, byUser = false, text = "Once upon", look = MessageLook.Writing)
    val writingPage = ChatPageState.Shown(page(earlier + writing, writing = true))
    var ui by mutableStateOf(ChatUi(writingPage, null, null, MessageWorkUi.Idle))
    setContent {
      Box(Modifier.size(phone, 800.dp)) {
        GlorianaTheme(WidthClass.of(phone)) { Content(ui, TextFieldState(), Recorded()) }
      }
    }
    waitForIdle()

    val failed = writing.copy(look = MessageLook.Failed(failure = null, logId = null))
    ui = ChatUi(ChatPageState.Shown(page(earlier + failed)), null, null, MessageWorkUi.Idle)
    waitForIdle()

    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val retry = onNodeWithText(text(Res.string.retry)).getBoundsInRoot()
    assertTrue(retry.top >= list.top && retry.bottom <= list.bottom, "Retry at $retry, messages at $list")
  }

  @Test
  fun `the latest message stays fully in view as the keyboard opens, resizes and closes`() = runComposeUiTest {
    val chat = ResizableChat(longChat)
    showResizable(chat)
    listOf(450.dp, 520.dp, 380.dp, 800.dp).forEach { keyboardLeaves ->
      chat.height = keyboardLeaves
      waitForIdle()
      assertFullyShown(longChat.last())
    }
  }

  @Test
  fun `the first frame after the keyboard opens already shows the latest message in full`() = runComposeUiTest {
    val chat = ResizableChat(longChat)
    showResizable(chat)
    mainClock.autoAdvance = false
    chat.height = 450.dp
    mainClock.advanceTimeByFrame()
    assertFullyShown(longChat.last())
  }

  @Test
  fun `a reply streaming while the keyboard is open grows in full view`() = runComposeUiTest {
    val reply = shownMessage(Uuid.random(), byUser = false, text = "Once", look = MessageLook.Writing)
    val chat = ResizableChat(longChat + reply)
    showResizable(chat)
    chat.height = 450.dp
    waitForIdle()
    (1..6).map { reply.copy(text = "Once upon a time, ".repeat(it * 2)) }.forEach { grown ->
      chat.messages = longChat + grown
      waitForIdle()
      assertFullyShown(grown)
    }
  }

  @Test
  fun `a message sent while the keyboard is open shows in full`() = runComposeUiTest {
    val chat = ResizableChat(longChat)
    showResizable(chat)
    chat.height = 450.dp
    waitForIdle()
    val sent = shownMessage(Uuid.random(), byUser = true, text = "Hello again.", look = MessageLook.Complete)
    chat.messages = longChat + sent
    waitForIdle()
    assertFullyShown(sent)
  }

  @Test
  fun `a reader scrolled back is not pulled to the latest as the keyboard opens or a message arrives`() =
    runComposeUiTest {
      val chat = ResizableChat(longChat)
      showResizable(chat)
      repeat(longChat.size) { onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() } }
      assertFullyShown(longChat.first())
      chat.height = 450.dp
      waitForIdle()
      assertScrolledBack()
      val later = shownMessage(Uuid.random(), byUser = false, text = "Later.", look = MessageLook.Complete)
      chat.messages = longChat + later
      waitForIdle()
      assertScrolledBack()
      onNodeWithText(later.text, useUnmergedTree = true).assertDoesNotExist()
    }

  @Test
  fun `sending while scrolled back to an older message brings the sent one into view`() = runComposeUiTest {
    val chat = ResizableChat(longChat)
    showResizable(chat, draft = TextFieldState("Typed"))
    repeat(longChat.size) { onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() } }
    assertScrolledBack()
    onNodeWithContentDescription(text(Res.string.composer_send)).performClick()
    val sent = shownMessage(Uuid.random(), byUser = true, text = "And now?", look = MessageLook.Complete)
    chat.messages = longChat + sent
    waitForIdle()
    assertFullyShown(sent)
    onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertDoesNotExist()
  }

  @Test
  fun `a message of the user's that arrives without a send leaves a reader scrolled back where they are`() =
    runComposeUiTest {
      val chat = ResizableChat(longChat)
      showResizable(chat)
      repeat(longChat.size) { onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() } }
      val restored = shownMessage(Uuid.random(), byUser = true, text = "Restored.", look = MessageLook.Complete)
      chat.messages = longChat + restored
      waitForIdle()
      assertScrolledBack()
      onNodeWithText(restored.text, useUnmergedTree = true).assertDoesNotExist()
    }

  @Test
  fun `with the keyboard open, scrolling still reaches the first and the latest message`() = runComposeUiTest {
    val chat = ResizableChat(longChat)
    showResizable(chat)
    chat.height = 450.dp
    waitForIdle()
    val list = onNode(hasScrollToIndexAction())
    list.performScrollToIndex(longChat.lastIndex)
    assertFullyShown(longChat.first())
    list.performScrollToIndex(0)
    assertFullyShown(longChat.last())
  }

  @Test
  fun `a short chat starts at the top, under the header`() = runComposeUiTest {
    val greeting = longChat.first()
    showResizable(ResizableChat(listOf(greeting)))
    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val shown = onNodeWithText(greeting.text, useUnmergedTree = true).getBoundsInRoot()
    assertTrue(shown.top - list.top < (list.bottom - list.top) / 4, "greeting at $shown, messages at $list")
  }

  @Test
  fun `on a phone, the composer field sits below the last message and the shortcut bar sits flush at the bottom`() =
    runComposeUiTest {
      val chat = ResizableChat(longChat).apply { height = 600.dp }
      showResizable(chat)
      val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
      val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
      val shortcutBar = onNodeWithTag(SHORTCUT_BAR_TAG).getBoundsInRoot()
      val macro = onNodeWithContentDescription(text(Res.string.shortcut_insert_macro)).getBoundsInRoot()
      val lastText = onNodeWithText(longChat.last().text.trim(), substring = true, useUnmergedTree = true)
        .getBoundsInRoot()
      val moreButtons = onAllNodes(
        SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(Res.string.message_more))),
      )
      val lastMore = (0 until moreButtons.fetchSemanticsNodes().size)
        .map { moreButtons[it].getBoundsInRoot() }
        .maxBy { it.bottom }
      val keyHint = onNodeWithText(text(Res.string.composer_hint_send)).getBoundsInRoot()
      assertEquals(list.bottom, field.top)
      assertEquals(14.dp, list.bottom - lastMore.bottom)
      assertEquals(4.dp, keyHint.top - field.bottom)
      assertEquals(4.dp, shortcutBar.top - keyHint.bottom)
      assertEquals(0.dp, 600.dp - shortcutBar.bottom)
      assertEquals(26.dp, lastMore.top - lastText.bottom)
      assertTrue(shortcutBar.height >= 48.dp, "shortcutBar $shortcutBar shrunk below touch target")
      assertTrue(macro.height >= 32.dp, "macro $macro cut off")
      assertTrue(lastMore.bottom <= list.bottom, "lastMore $lastMore clipped by list $list")
    }

  @Test
  fun `on expanded widths, the field sits 6 dp below the list with the hint row between field and bar`() =
    runComposeUiTest {
      val ui = ChatUi(ChatPageState.Shown(page(longChat)), note = null, ask = null, work = MessageWorkUi.Idle)
      setContent {
        Box(Modifier.size(1000.dp, 600.dp)) {
          GlorianaTheme(WidthClass.Expanded) { Content(ui, TextFieldState(), Recorded()) }
        }
      }
      waitForIdle()
      val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
      val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
      val shortcutBar = onNodeWithTag(SHORTCUT_BAR_TAG).getBoundsInRoot()
      val moreButtons = onAllNodes(
        SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(Res.string.message_more))),
      )
      val lastMore = (0 until moreButtons.fetchSemanticsNodes().size)
        .map { moreButtons[it].getBoundsInRoot() }
        .maxBy { it.bottom }
      val keyHint = onNodeWithText(text(Res.string.composer_hint_send)).getBoundsInRoot()
      assertEquals(list.bottom, field.top)
      assertEquals(6.dp, list.bottom - lastMore.bottom)
      assertEquals(4.dp, keyHint.top - field.bottom)
      assertEquals(4.dp, shortcutBar.top - keyHint.bottom)
      assertEquals(4.dp, 600.dp - shortcutBar.bottom)
      assertEquals(40.dp, shortcutBar.height)
    }

  @Test
  fun `only the latest Character message shows More while older ones keep Swipes and long-press menu`() =
    runComposeUiTest {
      val olderPlain = shownMessage(Uuid.random(), byUser = false, text = "Older plain.", look = MessageLook.Complete)
      val olderSwiped = shownMessage(
        Uuid.random(),
        byUser = false,
        text = "Older swiped.",
        look = MessageLook.Complete,
        swipes = SwipePlace(1, 2, onLatest = false),
      )
      val user = shownMessage(Uuid.random(), byUser = true, text = "User reply.", look = MessageLook.Complete)
      val latest = shownMessage(Uuid.random(), byUser = false, text = "Latest reply.", look = MessageLook.Complete)
      val ui = ChatUi(
        ChatPageState.Shown(page(listOf(olderPlain, olderSwiped, user, latest))),
        note = null,
        ask = null,
        work = MessageWorkUi.Idle,
      )
      var expectedBubbleToBubbleGap = 0.dp
      setContent {
        Box(Modifier.size(phone, 800.dp)) {
          GlorianaTheme(WidthClass.of(phone)) {
            val padding = GlorianaTheme.chat.characterBubble.padding
            expectedBubbleToBubbleGap =
              padding.calculateBottomPadding() + GlorianaTheme.spacing.s16 + padding.calculateTopPadding()
            Content(ui, TextFieldState(), Recorded())
          }
        }
      }
      waitForIdle()

      val moreNodes = onAllNodes(
        SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(Res.string.message_more))),
      )
      moreNodes.assertCountEquals(1)
      val latestBottom = onNodeWithText(latest.text, useUnmergedTree = true).getBoundsInRoot().bottom
      assertTrue(moreNodes[0].getBoundsInRoot().top > latestBottom, "More should sit under latest Character message")
      onNodeWithContentDescription(runBlocking { getString(Res.string.swipe_count_spoken, 1, 2) }).assertExists()

      val olderPlainBottom = onNodeWithText(olderPlain.text, useUnmergedTree = true).getBoundsInRoot().bottom
      val olderSwipedTop = onNodeWithText(olderSwiped.text, useUnmergedTree = true).getBoundsInRoot().top
      assertEquals(expectedBubbleToBubbleGap, olderSwipedTop - olderPlainBottom)

      onNodeWithText(olderPlain.text, useUnmergedTree = true).performTouchInput { longClick() }
      waitForIdle()
      onNodeWithText(text(Res.string.message_copy)).assertExists()
    }

  @Test
  fun `a trailing user message still leaves More on the latest Character message only`() = runComposeUiTest {
    val older = shownMessage(Uuid.random(), byUser = false, text = "Earlier reply.", look = MessageLook.Complete)
    val latest = shownMessage(Uuid.random(), byUser = false, text = "Latest character.", look = MessageLook.Complete)
    val trailing = shownMessage(Uuid.random(), byUser = true, text = "User last.", look = MessageLook.Complete)
    show(page(listOf(older, latest, trailing)))

    val moreNodes = onAllNodes(
      SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(Res.string.message_more))),
    )
    moreNodes.assertCountEquals(1)
    val latestBottom = onNodeWithText(latest.text, useUnmergedTree = true).getBoundsInRoot().bottom
    val trailingTop = onNodeWithText(trailing.text, useUnmergedTree = true).getBoundsInRoot().top
    val moreTop = moreNodes[0].getBoundsInRoot().top
    assertTrue(moreTop in latestBottom..trailingTop, "More $moreTop should sit under latest Character message")
  }

  private fun streamingParagraphs(count: Int) =
    (1..count).joinToString("\n\n") { "Paragraph $it. " + "Streaming words keep arriving here. ".repeat(4) }

  @Test
  fun `at the bottom, a streaming reply that grows past the screen stays pinned to the bottom`() = runComposeUiTest {
    val reply = shownMessage(Uuid.random(), byUser = false, text = streamingParagraphs(6), look = MessageLook.Writing)
    val chat = ResizableChat(longChat + reply)
    showResizable(chat)
    val listBounds = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    val bottomBefore = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
      .bottom
    assertTrue(bottomBefore <= listBounds.bottom, "initial bottom $bottomBefore outside list $listBounds")

    listOf(10, 14, 18).forEach { count ->
      chat.messages = longChat + reply.copy(text = streamingParagraphs(count))
      waitForIdle()
      val bottomAfter = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
        .bottom
      assertEquals(bottomBefore, bottomAfter)
      onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertDoesNotExist()
    }
  }

  @Test
  fun `scrolled up inside a streaming reply, streamed growth keeps the top of the reply in place`() =
    runComposeUiTest {
      val reply = shownMessage(
        Uuid.random(),
        byUser = false,
        text = streamingParagraphs(12),
        look = MessageLook.Writing,
      )
      val chat = ResizableChat(longChat + reply)
      showResizable(chat)
      val list = onNode(hasScrollToIndexAction())
      list.performTouchInput { swipeDown() }
      waitForIdle()
      onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertExists()
      val topBefore = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
        .top

      listOf(15, 18, 22).forEach { count ->
        chat.messages = longChat + reply.copy(text = streamingParagraphs(count))
        waitForIdle()
        val topAfter = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
          .getUnclippedBoundsInRoot()
          .top
        assertEquals(topBefore, topAfter)
        onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertExists()
      }

      mainClock.autoAdvance = false
      chat.messages = longChat + reply.copy(text = streamingParagraphs(26))
      mainClock.advanceTimeByFrame()
      val topOnFirstFrame = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
        .top
      assertEquals(topBefore, topOnFirstFrame)
    }

  @Test
  fun `returning to the bottom after reading a streaming reply resumes following`() = runComposeUiTest {
    val reply = shownMessage(Uuid.random(), byUser = false, text = streamingParagraphs(12), look = MessageLook.Writing)
    val chat = ResizableChat(longChat + reply)
    showResizable(chat)
    val list = onNode(hasScrollToIndexAction())
    val pinnedBottom = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
      .bottom

    list.performTouchInput { swipeDown() }
    waitForIdle()
    val topWhileReading = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
      .getUnclippedBoundsInRoot()
      .top
    chat.messages = longChat + reply.copy(text = streamingParagraphs(15))
    waitForIdle()
    assertEquals(
      topWhileReading,
      onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot().top,
    )

    repeat(8) { list.performTouchInput { swipeUp() } }
    waitForIdle()
    onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertDoesNotExist()

    listOf(18, 22).forEach { count ->
      chat.messages = longChat + reply.copy(text = streamingParagraphs(count))
      waitForIdle()
      val bottomAfter = onNodeWithText("Paragraph 1.", substring = true, useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
        .bottom
      assertEquals(pinnedBottom, bottomAfter)
      onNodeWithContentDescription(text(Res.string.jump_to_latest)).assertDoesNotExist()
    }
  }
}
