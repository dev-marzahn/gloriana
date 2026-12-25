package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private suspend fun <T> awaiting(what: String, step: suspend () -> T): T = try {
  step()
} catch (hang: TimeoutCancellationException) {
  throw AssertionError("Still waiting for $what", hang)
}

@OptIn(ExperimentalCoroutinesApi::class)
class MessageWorkTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private class Opened(val chat: ChatViewModel, val id: Uuid, val library: LiveLibrary) {
    private val replies = library.koin.get<ReplyWriter>()

    suspend fun act(intent: ChatIntent) = withContext(Dispatchers.Main) { chat.on(intent) }

    suspend fun awaitUi(what: String, until: (ChatUi) -> Boolean): ChatUi = awaiting(what) { chat.ui.first(until) }

    suspend fun awaitLastShown(what: String, last: Uuid): List<ShownMessage> =
      checkNotNull(awaitUi(what) { it.state.page?.messages?.lastOrNull()?.id == last }.state.page).messages

    suspend fun awaitLastWritten(text: String): ShownMessage {
      val written = awaitUi("\"$text\" to be shown last") { ui ->
        ui.state.page?.takeUnless { it.generating }?.messages?.last()?.text == text
      }
      return checkNotNull(written.state.page).messages.last()
    }

    suspend fun stored(): List<ChatMessage> = awaitStored("the stored messages") { true }

    suspend fun awaitStored(what: String, until: (List<ChatMessage>) -> Boolean): List<ChatMessage> =
      awaiting(what) { library.koin.get<ChatRepository>().messages(id).first(until) }

    suspend fun send(text: String) {
      assertIs<ReplyStartResult.Started>(awaiting("\"$text\" to be sent") { replies.send(id, text) })
    }

    suspend fun awaitFailedReply() {
      awaiting("the reply to fail") { replies.replies.first { it[id] is LiveReply.Failed } }
    }

    val draft: String get() = library.koin.get<ChatDrafts>().current(id)
  }

  private suspend fun CoroutineScope.openedWithAFailedReply(library: LiveLibrary): Opened {
    val opened = startedChatIn(library)
    opened.send("Hi")
    opened.awaitFailedReply()
    showOnScreen(opened)
    return opened
  }

  private suspend fun startedChatIn(library: LiveLibrary): Opened {
    val id = awaiting("the chat to start") { library.startedChat() }
    return Opened(library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }, id, library)
  }

  private suspend fun CoroutineScope.showOnScreen(opened: Opened) {
    launch(Dispatchers.Main) { opened.chat.ui.collect {} }
    withContext(Dispatchers.Main) { opened.chat.show(opened.id) }
    opened.awaitUi("the chat's page") { it.state.page != null }
  }

  private fun runInLibrary(extraModule: Module = module {}, test: suspend CoroutineScope.(LiveLibrary) -> Unit) =
    LiveLibrary.use(extraModule = extraModule) { library ->
      runBlocking {
        withTimeout(HANG_LIMIT) {
          test(library)
          coroutineContext.cancelChildren()
        }
      }
    }

  private fun runWithChat(test: suspend Opened.() -> Unit) = runInLibrary { library ->
    openedWithAFailedReply(library).test()
  }

  @Test
  fun anEditSavedInPlaceRewritesTheMessageAndClosesTheField() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.StartEdit(greeting.id))
    awaitUi("the edit field to open") { it.work.editing != null }
    act(MessageIntent.Typed("Good evening, traveller."))

    act(MessageIntent.SaveEdit)

    awaitUi("the edit field to close") { it.work.editing == null }
    val rewritten = awaitStored("the rewritten greeting") { it.first().shown.text != greeting.shown.text }
    assertEquals("Good evening, traveller.", rewritten.first().shown.text)
  }

  @Test
  fun anEditSavedEmptyStaysOpenAndSaysSo() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.StartEdit(greeting.id))
    awaitUi("the edit field to open") { it.work.editing != null }
    act(MessageIntent.Typed("  "))

    act(MessageIntent.SaveEdit)

    val refused = awaitUi("the edit field to say it is empty") { it.work.editing?.empty == true }
    assertTrue(refused.work.editing?.saving == false)
    assertEquals(greeting.shown.text, stored().first().shown.text)
  }

  @Test
  fun recallRemovesTheMessageAndAllAfterItPutsItsTextInTheComposerAndUndoPutsItAllBack() = runWithChat {
    val before = stored()
    val sent = before[1]

    act(MessageIntent.Recall(sent.id))

    val recalled = awaitUi("the recalled message") { it.work.recalled != null }.work.recalled
    assertEquals(RecallBox(count = 2, tookReply = false), recalled)
    val left = awaitStored("the recalled messages to be removed") { it.size == 1 }
    assertEquals(listOf(before.first().id), left.map { it.id })
    assertEquals("Hi", draft)

    act(MessageIntent.Undo)

    val restored = awaitStored("the recalled messages to come back") { it.size == before.size }
    assertEquals(before.map { it.id }, restored.map { it.id })
    awaitUi("the recall to be undone") { it.work.recalled == null }
    assertEquals("", draft)
  }

  @Test
  fun anImpersonationFailingAwayFromItsChatPutsTheTextBackAndSaysSoOnReturn() {
    val chatLeft = CompletableDeferred<Unit>()
    val failsOnceChatLeft = ModelApi { _, _ ->
      flow {
        chatLeft.await()
        emit(ModelEvent.Failed(ModelApiError.Unreachable))
      }
    }
    runInLibrary(module { single<ModelApi> { failsOnceChatLeft } }) { library ->
      val first = awaiting("the first chat to start") { library.startedChat() }
      val other = awaiting("the other chat to start") { library.startedChat() }
      val drafts = library.koin.get<ChatDrafts>()
      val impersonations = library.koin.get<ImpersonationWriter>().impersonations
      val chat = library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
      val opened = Opened(chat, first, library)
      val shownOnScreen = launch(Dispatchers.Main) { chat.ui.collect {} }
      withContext(Dispatchers.Main) {
        chat.show(first)
        drafts.field(first).setTextAndPlaceCursorAtEnd("My own words")
      }
      opened.awaitUi("the first chat's page") { it.state.page != null }

      opened.act(MessageIntent.Impersonate)
      awaiting("the impersonation to be writing") {
        impersonations.first { it[first] is LiveImpersonation.Writing }
      }
      withContext(Dispatchers.Main) { chat.show(other) }
      awaiting("the screen to go") { shownOnScreen.cancelAndJoin() }
      chatLeft.complete(Unit)

      awaiting("the failed impersonation to be gone") { impersonations.first { first !in it } }
      assertEquals("My own words", drafts.current(first))
      withContext(Dispatchers.Main) { chat.show(first) }
      opened.awaitUi("the note that the impersonation failed") { it.note is ChatNote.ImpersonateFailed }
    }
  }

  @Test
  fun aNewSwipeIsShownAndSwitchingBackShowsTheOneBeforeItWhichCanBeContinued() {
    val answers = ArrayDeque(listOf("One", "Two", " and a half"))
    val answersInTurn = ModelApi { _, _ ->
      flowOf(ModelEvent.TextDelta(answers.removeFirst()), ModelEvent.Finish(FinishReason.Completed))
    }
    runInLibrary(module { single<ModelApi> { answersInTurn } }) { library ->
      val opened = startedChatIn(library).also { showOnScreen(it) }
      opened.send("Hi")
      val reply = opened.awaitLastWritten("One")

      opened.act(MessageIntent.NewSwipe(reply.id))
      assertEquals(ShownSwipe(index = 1, count = 2), opened.awaitLastWritten("Two").swipe)

      opened.act(MessageIntent.ShowSwipe(reply.id, 0))
      opened.awaitLastWritten("One")

      opened.act(MessageIntent.Continue(reply.id))
      opened.awaitLastWritten("One and a half")
    }
  }

  @Test
  fun howAChatAndItsMessagesAreDrawnIsSavedAndShown() = runWithChat {
    val greeting = stored().first()
    val blockSaved = CompletableDeferred<Long?>()

    act(ChatIntent.SetChatTierOverride(RenderingTier.Native))
    act(ChatIntent.SetChatScriptsAllowed(true))
    act(ChatIntent.SetBlockOpen(BlockKind.Reasoning, open = true, onSaved = blockSaved::complete))
    act(MessageIntent.AskToDrawAs(greeting.id))
    act(MessageIntent.SetDrawAs(greeting.id, RenderingTier.Web))

    val drawn = awaitUi("every choice to be shown") { ui ->
      val display = ui.state.page?.display
      display?.chatOverride == RenderingTier.Native && display.javaScript.chatScriptsAllowed &&
        display.blockStates[BlockKind.Reasoning] == true &&
        display.messageOverrides == mapOf(greeting.id to RenderingTier.Web)
    }
    assertEquals(drawn.state.page?.display?.blockRevisions?.get(BlockKind.Reasoning), blockSaved.await())
    assertNull(awaitUi("the question to close") { it.ask == null }.ask)
  }

  @Test
  fun twoChatsOnScreenKeepTheirOwnStateAndClosingOneLeavesTheOtherWorking() = runInLibrary { library ->
    val selecting = openedWithAFailedReply(library)
    val editing = openedWithAFailedReply(library)
    val selected = selecting.stored().last().id
    val greeting = editing.stored().first().id

    selecting.act(MessageIntent.Select(selected))
    selecting.act(MessageIntent.AskToDeleteSelected)
    library.failingWrite = ChatWritePoint.SwipeShown
    selecting.act(MessageIntent.ShowSwipe(selected, 0))
    editing.act(MessageIntent.StartEdit(greeting))
    editing.act(MessageIntent.Typed("Good evening, traveller."))

    val one = selecting.awaitUi("the note that the swipe was not switched") { it.note is ChatNote.NotDone }
    val other = editing.awaitUi("the typed edit") { it.work.editing?.changed == true }
    assertIs<ChatAsk.DeleteMessages>(one.ask)
    assertEquals(setOf(selected), one.work.selection?.ids)
    assertNull(one.work.editing)
    assertNull(other.note)
    assertNull(other.ask)
    assertNull(other.work.selection)

    val firstScreen = ViewModelStore().apply { put("chat", selecting.chat) }
    withContext(Dispatchers.Main) { firstScreen.clear() }

    assertFalse(selecting.chat.viewModelScope.isActive)
    editing.act(MessageIntent.SaveEdit)
    val rewritten = editing.awaitStored("the edit saved after the other chat closed") {
      it.first().shown.text == "Good evening, traveller."
    }
    assertEquals(greeting, rewritten.first().id)
  }

  @Test
  fun aSelectionHidesEveryPickedMessageAndLeavingItClearsIt() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.Select(greeting.id))
    awaitUi("the greeting to be selected") { it.work.selection?.ids == setOf(greeting.id) }

    act(MessageIntent.SelectAll)
    val all = stored().map { it.id }.toSet()
    awaitUi("every message to be selected") { it.work.selection?.ids == all }
    act(MessageIntent.HideSelected(true))

    val hidden = awaitStored("every message to be hidden") { messages -> messages.all { it.hidden } }
    assertTrue(hidden.all { it.hidden })
    act(MessageIntent.LeaveSelection)
    assertNull(awaitUi("the selection to be left") { it.work.selection == null }.work.selection)
  }

  @Test
  fun aReplyFollowedByAUserMessageHasNoSwipeControlUntilThatUserMessageIsDeleted() = runWithChat {
    val reply = stored().last()
    val initialLast = awaitLastShown("the reply to be shown last", reply.id).last()
    assertEquals(ShownSwipe(index = 0, count = 1), initialLast.swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, initialLast.swipeControl)

    send("Following up")
    val afterSecondSend = awaitStored("the second message and its reply") { it.size == 5 }
    val trailingUser = afterSecondSend[3]
    val secondReply = afterSecondSend[4]
    awaitFailedReply()

    act(MessageIntent.AskToDelete(secondReply.id))
    awaitUi("the ask to delete the second reply") { it.ask is ChatAsk.DeleteMessages }
    act(MessageIntent.ConfirmDelete)

    val withTrailingUser = awaitLastShown("the second reply to be deleted", trailingUser.id)
    assertNull(withTrailingUser.first { it.id == reply.id }.swipeControl)

    act(MessageIntent.AskToDelete(trailingUser.id))
    awaitUi("the ask to delete the user message") { it.ask is ChatAsk.DeleteMessages }
    act(MessageIntent.ConfirmDelete)

    val afterDelete = awaitLastShown("the user message to be deleted", reply.id)
    assertEquals(ShownSwipe(index = 0, count = 1), afterDelete.last().swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, afterDelete.last().swipeControl)
  }
}
