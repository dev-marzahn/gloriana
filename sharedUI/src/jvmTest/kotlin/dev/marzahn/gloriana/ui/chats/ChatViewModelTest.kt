package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.connections.AfterSave
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_gone
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.asyncOnWorkerThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private fun CoroutineScope.chatViewModel(library: LiveLibrary, saved: SavedStateHandle): ChatViewModel {
    val chat = library.viewModel<ChatViewModel> { parametersOf(saved) }
    launch(Dispatchers.Main) { chat.ui.collect {} }
    return chat
  }

  private suspend fun CoroutineScope.shownChat(
    library: LiveLibrary,
    id: Uuid,
    saved: SavedStateHandle = SavedStateHandle(),
  ): ChatViewModel {
    val chat = chatViewModel(library, saved)
    chat.showOnMain(id)
    chat.awaitUi { it.state.page != null }
    return chat
  }

  private suspend fun ChatViewModel.showOnMain(id: Uuid) = withContext(Dispatchers.Main) { show(id) }

  private suspend fun ChatViewModel.awaitUi(until: (ChatUi) -> Boolean): ChatUi =
    withTimeout(WAIT_MILLIS) { ui.first(until) }

  private suspend fun ChatViewModel.awaitPromptClosedWithTitle(title: String) =
    awaitUi { it.ask == null && it.state.page?.chat?.title == title }

  private suspend fun ChatViewModel.act(intent: ChatIntent) = withContext(Dispatchers.Main) { on(intent) }

  private suspend fun LiveLibrary.typed(id: Uuid, text: String) =
    withContext(Dispatchers.Main) { koin.get<ChatDrafts>().field(id).setTextAndPlaceCursorAtEnd(text) }

  private suspend fun LiveLibrary.messages(id: Uuid): List<ChatMessage> =
    koin.get<ChatRepository>().messages(id).first()

  private suspend fun LiveLibrary.connectionOf(id: Uuid): Uuid? =
    koin.get<ChatRepository>().chat(id).first()?.connectionId

  private suspend fun LiveLibrary.failedReplyWithNoConnection(): Uuid {
    val id = startedChat()
    val replies = koin.get<ReplyWriter>()
    assertIs<ReplyStartResult.Started>(replies.send(id, "Hi"))
    withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] is LiveReply.Failed } }
    clearConnectionOf(id)
    assertNull(connectionOf(id))
    return id
  }

  @Test
  fun retryOnAFailedReplyWithNoConnectionRetriesItOnceAConnectionIsPickedAndLeavesTheDraftAlone() = LiveLibrary.use {
    library ->
    runBlocking {
      val id = library.failedReplyWithNoConnection()
      val picked = library.created("Other", baseUrl = UNREACHABLE).id
      val chat = shownChat(library, id)
      library.typed(id, "Not meant to be sent")
      assertEquals(0, library.messages(id).last().shown.index)

      chat.act(ChatIntent.Retry)
      chat.awaitUi { it.ask == ChatAsk.PickConnectionToSend }
      chat.act(ChatIntent.SendWith(picked))

      val retried = withTimeout(WAIT_MILLIS) {
        library.koin.get<ChatRepository>().messages(id).first { it.last().shown.index == 1 }
      }
      assertEquals(listOf("Hi"), retried.filter { it.role == MessageRole.User }.map { it.shown.text })
      assertEquals(picked, library.connectionOf(id))
      assertEquals("Not meant to be sent", library.koin.get<ChatDrafts>().current(id))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun retryWithNoConnectionRunsOnceAConnectionCreatedForTheChatIsSavedToItWithNoPageShown() = LiveLibrary.use {
    library ->
    runBlocking {
      val id = library.failedReplyWithNoConnection()
      val created = library.created("Made", baseUrl = UNREACHABLE).id
      val chat = library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
      val shown = launch(Dispatchers.Main) { chat.ui.collect {} }
      chat.showOnMain(id)
      chat.awaitUi { it.state.page != null }

      chat.act(ChatIntent.Retry)
      chat.awaitUi { it.ask != null }
      chat.act(ChatIntent.CreateConnection(id.newConnectionForm()))
      shown.cancel()
      library.koin.get<ChatRepository>().change(id, ChatSettingChange.Connection(created))

      val retried = withTimeout(WAIT_MILLIS) {
        library.koin.get<ChatRepository>().messages(id).first { it.last().shown.index == 1 }
      }
      assertEquals(listOf("Hi"), retried.filter { it.role == MessageRole.User }.map { it.shown.text })
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSendWaitingForACreatedConnectionIsDroppedWhenAConnectionIsPickedInstead() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat(connected = false)
      val picked = library.connections().single().id
      val chat = shownChat(library, id)
      library.typed(id, "Hi")

      chat.act(ChatIntent.Send)
      chat.awaitUi { it.ask != null }
      chat.act(ChatIntent.CreateConnection(id.newConnectionForm()))
      chat.act(ChatIntent.Change(PickerKind.Connection, picked))
      chat.awaitUi { it.state.page?.chat?.connectionId == picked }

      assertEquals(listOf(MessageRole.Character), library.messages(id).map { it.role })
      assertEquals("Hi", library.koin.get<ChatDrafts>().current(id))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSendWaitingForACreatedConnectionIsDroppedWhenItsFormIsLeftUnsaved() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat(connected = false)
      val later = library.connections().single().id
      val chat = shownChat(library, id)
      library.typed(id, "Hi")
      chat.act(ChatIntent.Send)
      chat.awaitUi { it.ask != null }
      val form = id.newConnectionForm()
      chat.act(ChatIntent.CreateConnection(form))

      chat.act(ChatIntent.ConnectionFormClosed(form))
      withTimeout(WAIT_MILLIS) { chat.awaitedConnectionForm.first { it == null } }
      library.koin.get<ChatRepository>().change(id, ChatSettingChange.Connection(later))
      chat.awaitUi { it.state.page?.chat?.connectionId == later }

      assertEquals(listOf(MessageRole.Character), library.messages(id).map { it.role })
      assertEquals("Hi", library.koin.get<ChatDrafts>().current(id))
      coroutineContext.cancelChildren()
    }
  }

  private fun Uuid.newConnectionForm() =
    ConnectionRoute.New(NewConnectionStart.FromNothing, Opening.fresh(UuidV7IdFactory), AfterSave.UseInChat(this))

  @Test
  fun aDismissedConnectionPickerLeavesNothingToSendWhenAConnectionIsPickedLater() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat(connected = false)
      val picked = library.connections().single().id
      val chat = shownChat(library, id)
      library.typed(id, "Hi")

      chat.act(ChatIntent.Send)
      chat.awaitUi { it.ask == ChatAsk.PickConnectionToSend }
      chat.act(ChatIntent.DismissAsk)
      chat.act(ChatIntent.SendWith(picked))

      assertNull(library.connectionOf(id))
      assertEquals(listOf(MessageRole.Character), library.messages(id).map { it.role })
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSendWaitingForAConnectionIsDroppedWhenThePageShowsAnotherChat() = LiveLibrary.use { library ->
    runBlocking {
      val first = library.startedChat(connected = false)
      val second = library.startedChat(connected = false)
      val picked = library.connections().first().id
      val chat = shownChat(library, first)
      library.typed(first, "Hi")

      chat.act(ChatIntent.Send)
      chat.awaitUi { it.ask == ChatAsk.PickConnectionToSend }
      chat.showOnMain(second)
      chat.act(ChatIntent.SendWith(picked))

      assertNull(library.connectionOf(second))
      assertEquals("Hi", library.koin.get<ChatDrafts>().current(first))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun textTypedWhileAMessageIsBeingSentStaysInTheField() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)
      val replies = library.koin.get<ReplyWriter>()
      val drafts = library.koin.get<ChatDrafts>()
      library.typed(id, "Hi")
      library.writes.hold()
      try {
        chat.act(ChatIntent.Send)
        library.writes.awaitCaught()
        assertEquals("", drafts.current(id))
        library.typed(id, "And then")
      } finally {
        library.writes.release()
      }

      withTimeout(WAIT_MILLIS) { replies.replies.first { it[id] != null && it[id] !is LiveReply.Writing } }
      assertEquals("And then", drafts.current(id))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aChatAlreadyDeletedWhenItsPageOpensClosesThePageAndSaysSo() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      assertEquals(ChatDeleteResult.Deleted, library.koin.get<ChatRepository>().delete(id))
      val said = async { library.koin.get<AppMessages>().messages.first().text }
      val chat = chatViewModel(library, SavedStateHandle())

      chat.showOnMain(id)

      assertEquals(id, withTimeout(WAIT_MILLIS) { chat.closed.first { it != null } })
      assertEquals(getString(Res.string.chat_gone), withTimeout(WAIT_MILLIS) { said.await() })
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun theDraftComesBackFromSavedStateAndIsSavedAsItIsTyped() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val saved = SavedStateHandle(mapOf(savedDraftKey(id) to "Half a thought"))
      shownChat(library, id, saved)

      assertEquals("Half a thought", library.koin.get<ChatDrafts>().current(id))

      library.typed(id, "A whole thought")
      Snapshot.sendApplyNotifications()
      withTimeout(WAIT_MILLIS) { saved.getStateFlow(savedDraftKey(id), "").first { it == "A whole thought" } }

      library.typed(id, "")
      Snapshot.sendApplyNotifications()
      withTimeout(WAIT_MILLIS) { saved.getStateFlow<String?>(savedDraftKey(id), null).first { it == null } }
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aChatThatGoesAwayForgetsItsDraft() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val saved = SavedStateHandle()
      val chat = shownChat(library, id, saved)
      val drafts = library.koin.get<ChatDrafts>()
      library.typed(id, "Unsent")
      Snapshot.sendApplyNotifications()
      withTimeout(WAIT_MILLIS) { saved.getStateFlow(savedDraftKey(id), "").first { it == "Unsent" } }

      assertEquals(ChatDeleteResult.Deleted, library.koin.get<ChatRepository>().delete(id))
      withTimeout(WAIT_MILLIS) { chat.closed.first { it == id } }

      assertEquals(false, saved.contains(savedDraftKey(id)))
      assertEquals("", drafts.current(id))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aRenameWritesTheTrimmedOneLineTitleAndClosesThePrompt() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)

      chat.act(ChatIntent.AskToRename)
      chat.awaitUi { it.ask == ChatAsk.Rename() }
      chat.act(ChatIntent.Rename("  A walk\nwith Ada "))

      chat.awaitPromptClosedWithTitle("A walk with Ada")
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aTitleUnchangedAfterTrimmingClosesThePromptWithNoWrite() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)
      library.failingWrite = ChatWritePoint.TitleWritten

      chat.act(ChatIntent.AskToRename)
      chat.awaitUi { it.ask == ChatAsk.Rename() }
      chat.act(ChatIntent.Rename(" Ada "))

      chat.awaitPromptClosedWithTitle("Ada")
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aRefusedTitleWritesNothingAndLeavesThePromptOpen() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)

      chat.act(ChatIntent.AskToRename)
      chat.awaitUi { it.ask == ChatAsk.Rename() }
      chat.act(ChatIntent.Rename(" \n "))
      chat.act(ChatIntent.Rename("a".repeat(101)))

      val acceptedOnlyIfThePromptIsOpenAndIdle = "A walk with Ada"
      chat.act(ChatIntent.Rename(acceptedOnlyIfThePromptIsOpenAndIdle))
      chat.awaitPromptClosedWithTitle(acceptedOnlyIfThePromptIsOpenAndIdle)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aRenameThatFailsKeepsThePromptOpenWithItsNoteAndTheOldTitle() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)
      chat.act(ChatIntent.AskToRename)

      library.storageFullAt = ChatWritePoint.TitleWritten
      chat.act(ChatIntent.Rename("A walk with Ada"))
      chat.awaitUi { it.ask == ChatAsk.Rename(failure = RenameFailure.StorageFull) }

      library.storageFullAt = null
      library.failingWrite = ChatWritePoint.TitleWritten
      chat.act(ChatIntent.Rename("A walk with Ada"))
      chat.awaitUi { it.ask == ChatAsk.Rename(failure = RenameFailure.Failed) }

      assertEquals("Ada", library.koin.get<ChatRepository>().chat(id).first()?.title)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aDeleteRefusedWhileAReplyIsStartingShowsTheNotDeletedNoteOnConfirmAndOnRetry() = LiveLibrary.use { library ->
    runBlocking {
      val id = library.startedChat()
      val chat = shownChat(library, id)
      library.refuseChangesTo("messages")
      library.writes.hold()
      val sending = asyncOnWorkerThread { library.koin.get<ReplyWriter>().send(id, "Hi") }
      try {
        library.writes.awaitCaught()

        chat.act(ChatIntent.AskToDelete)
        chat.act(ChatIntent.ConfirmDelete)
        chat.awaitUi { it.note == ChatNote.NotDeleted && it.ask == null }

        chat.act(ChatIntent.RetryDelete)
      } finally {
        library.writes.release()
      }
      assertEquals(ReplyStartResult.Failed, sending.await())

      chat.act(ChatIntent.RetryDelete)
      assertEquals(id, withTimeout(WAIT_MILLIS) { chat.closed.first { it != null } })
      coroutineContext.cancelChildren()
    }
  }
}
