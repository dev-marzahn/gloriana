package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class MessageWorkTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private class Opened(val chat: ChatViewModel, val id: Uuid, val library: LiveLibrary) {
    suspend fun act(intent: ChatIntent) = withContext(Dispatchers.Main) { chat.on(intent) }

    suspend fun awaitUi(until: (ChatUi) -> Boolean): ChatUi = withTimeout(WAIT_MILLIS) { chat.ui.first(until) }

    suspend fun stored(until: (List<ChatMessage>) -> Boolean = { true }): List<ChatMessage> =
      withTimeout(WAIT_MILLIS) { library.koin.get<ChatRepository>().messages(id).first(until) }

    val draft: String get() = library.koin.get<ChatDrafts>().current(id)
  }

  private suspend fun CoroutineScope.openedWithAFailedReply(library: LiveLibrary): Opened {
    val id = library.startedChat()
    val replies = library.koin.get<ReplyWriter>()
    assertIs<ReplyStartResult.Started>(replies.send(id, "Hi"))
    withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] is LiveReply.Failed } }
    val chat = library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
    launch(Dispatchers.Main) { chat.ui.collect {} }
    withContext(Dispatchers.Main) { chat.show(id) }
    val opened = Opened(chat, id, library)
    opened.awaitUi { it.state.page != null }
    return opened
  }

  private fun runWithChat(test: suspend Opened.() -> Unit) = LiveLibrary.use { library ->
    runBlocking {
      openedWithAFailedReply(library).test()
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun anEditSavedInPlaceRewritesTheMessageAndClosesTheField() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.StartEdit(greeting.id))
    awaitUi { it.work.editing != null }
    act(MessageIntent.Typed("Good evening, traveller."))

    act(MessageIntent.SaveEdit)

    awaitUi { it.work.editing == null }
    assertEquals("Good evening, traveller.", stored { it.first().shown.text != greeting.shown.text }.first().shown.text)
  }

  @Test
  fun anEditSavedEmptyStaysOpenAndSaysSo() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.StartEdit(greeting.id))
    awaitUi { it.work.editing != null }
    act(MessageIntent.Typed("  "))

    act(MessageIntent.SaveEdit)

    assertTrue(awaitUi { it.work.editing?.empty == true }.work.editing?.saving == false)
    assertEquals(greeting.shown.text, stored().first().shown.text)
  }

  @Test
  fun recallRemovesTheMessageAndAllAfterItPutsItsTextInTheComposerAndUndoPutsItAllBack() = runWithChat {
    val before = stored()
    val sent = before[1]

    act(MessageIntent.Recall(sent.id))

    assertEquals(RecallBox(count = 2, tookReply = false), awaitUi { it.work.recalled != null }.work.recalled)
    assertEquals(listOf(before.first().id), stored { it.size == 1 }.map { it.id })
    assertEquals("Hi", draft)

    act(MessageIntent.Undo)

    assertEquals(before.map { it.id }, stored { it.size == before.size }.map { it.id })
    awaitUi { it.work.recalled == null }
    assertEquals("", draft)
  }

  @Test
  fun anImpersonationFailingAwayFromItsChatPutsTheTextBackAndSaysSoOnReturn() = LiveLibrary.use { library ->
    ServerSocket(0).use { host ->
      runBlocking {
        library.created("Held", baseUrl = "http://127.0.0.1:${host.localPort}/v1")
        val first = library.startedChat()
        val other = library.startedChat()
        val drafts = library.koin.get<ChatDrafts>()
        val impersonations = library.koin.get<ImpersonationWriter>()
        val chat = library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
        val opened = Opened(chat, first, library)
        val shownOnScreen = launch(Dispatchers.Main) { chat.ui.collect {} }
        withContext(Dispatchers.Main) {
          chat.show(first)
          drafts.field(first).setTextAndPlaceCursorAtEnd("My own words")
        }
        opened.awaitUi { it.state.page != null }
        val request = async(Dispatchers.IO) { host.accept() }

        opened.act(MessageIntent.Impersonate)
        withTimeout(WAIT_MILLIS) { impersonations.impersonations.first { it[first] is LiveImpersonation.Writing } }
        withContext(Dispatchers.Main) { chat.show(other) }
        shownOnScreen.cancelAndJoin()
        request.await().close()

        withTimeout(WAIT_MILLIS) { impersonations.impersonations.first { first !in it } }
        assertEquals("My own words", drafts.current(first))
        withContext(Dispatchers.Main) { chat.show(first) }
        opened.awaitUi { it.note is ChatNote.ImpersonateFailed }
        coroutineContext.cancelChildren()
      }
    }
  }

  @Test
  fun aSelectionHidesEveryPickedMessageAndLeavingItClearsIt() = runWithChat {
    val greeting = stored().first()
    act(MessageIntent.Select(greeting.id))
    awaitUi { it.work.selection?.ids == setOf(greeting.id) }

    act(MessageIntent.SelectAll)
    val all = stored().map { it.id }.toSet()
    awaitUi { it.work.selection?.ids == all }
    act(MessageIntent.HideSelected(true))

    assertTrue(stored { messages -> messages.all { it.hidden } }.all { it.hidden })
    act(MessageIntent.LeaveSelection)
    assertNull(awaitUi { it.work.selection == null }.work.selection)
  }

  @Test
  fun aReplyFollowedByAUserMessageHasNoSwipeControlUntilThatUserMessageIsDeleted() = runWithChat {
    val reply = stored().last()
    val initialLast = awaitUi { it.state.page?.messages?.lastOrNull()?.id == reply.id }.state.page?.messages?.last()
    assertEquals(ShownSwipe(index = 0, count = 1), initialLast?.swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, initialLast?.swipeControl)

    val replies = library.koin.get<ReplyWriter>()
    assertIs<ReplyStartResult.Started>(replies.send(id, "Following up"))
    val afterSecondSend = stored { it.size == 5 }
    val trailingUser = afterSecondSend[3]
    val secondReply = afterSecondSend[4]
    withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] is LiveReply.Failed } }

    act(MessageIntent.AskToDelete(secondReply.id))
    awaitUi { it.ask is ChatAsk.DeleteMessages }
    act(MessageIntent.ConfirmDelete)

    val withTrailingUser = awaitUi { it.state.page?.messages?.lastOrNull()?.id == trailingUser.id }.state.page!!
    assertNull(withTrailingUser.messages.first { it.id == reply.id }.swipeControl)

    act(MessageIntent.AskToDelete(trailingUser.id))
    awaitUi { it.ask is ChatAsk.DeleteMessages }
    act(MessageIntent.ConfirmDelete)

    val afterDelete = awaitUi { it.state.page?.messages?.lastOrNull()?.id == reply.id }.state.page!!
    assertEquals(ShownSwipe(index = 0, count = 1), afterDelete.messages.last().swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, afterDelete.messages.last().swipeControl)
  }
}
