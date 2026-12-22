package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.keys.OsKeychain
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.logic.writing.WritingImprover
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.SecretText
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.MemoryKeychain
import dev.marzahn.gloriana.ui.testing.NoKeychain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val PASSPHRASE = "correct horse"
private val SAVED_DRAFT_TIMEOUT = 5.seconds

private class ScriptedModelApi : ModelApi {
  private val handlers = ArrayDeque<(List<PromptSection>, Connection) -> Flow<ModelEvent>>()

  fun enqueue(handler: (List<PromptSection>, Connection) -> Flow<ModelEvent>) {
    handlers.addLast(handler)
  }

  fun enqueueReply(vararg chunks: String) = enqueue { _, _ ->
    flow {
      chunks.forEach { emit(ModelEvent.TextDelta(it)) }
      emit(ModelEvent.Finish(FinishReason.Completed))
    }
  }

  fun enqueueFailure(error: ModelApiError) = enqueue { _, _ ->
    flow { emit(ModelEvent.Failed(error)) }
  }

  override fun reply(sections: List<PromptSection>, connection: Connection): Flow<ModelEvent> =
    handlers.removeFirst()(sections, connection)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ComposerImprovementTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private class Opened(
    val chat: ChatViewModel,
    val id: Uuid,
    val saved: SavedStateHandle,
    val library: LiveLibrary,
  ) {
    val drafts: ChatDrafts get() = library.koin.get()
    val improver: WritingImprover get() = library.koin.get()

    suspend fun act(intent: ChatIntent) = withContext(Dispatchers.Main) { chat.on(intent) }

    suspend fun show(chatId: Uuid) = withContext(Dispatchers.Main) { chat.show(chatId) }

    suspend fun type(text: String, chatId: Uuid = id) = withContext(Dispatchers.Main) {
      drafts.field(chatId).setTextAndPlaceCursorAtEnd(text)
      Snapshot.sendApplyNotifications()
    }

    suspend fun awaitUi(until: (ChatUi) -> Boolean): ChatUi = chat.ui.first(until)

    suspend fun awaitChatReleased() {
      library.koin.get<ReplyWriter>().replies.first { id !in it }
      improver.improvements.first { id !in it }
    }

    suspend fun assertSavedDraftBecomes(expected: String) {
      withContext(Dispatchers.Main) { Snapshot.sendApplyNotifications() }
      val flow = saved.getStateFlow<String?>(savedDraftKey(id), null)
      val reached = withContext(Dispatchers.Default) {
        withTimeoutOrNull(SAVED_DRAFT_TIMEOUT) { flow.first { it == expected } }
      }
      if (reached == null) {
        fail(
          "Saved draft did not become <$expected> within $SAVED_DRAFT_TIMEOUT; " +
            "last saved value was <${flow.value}>",
        )
      }
    }

    suspend fun stored(chatId: Uuid = id, until: (List<ChatMessage>) -> Boolean = { true }): List<ChatMessage> =
      library.koin.get<ChatRepository>().messages(chatId).first(until)

    val draft: String get() = drafts.current(id)
  }

  private fun withApi(
    keychain: OsKeychain = MemoryKeychain(),
    block: suspend TestScope.(LiveLibrary, ScriptedModelApi) -> Unit,
  ) {
    val api = ScriptedModelApi()
    LiveLibrary.use(keychain = keychain, extraModule = module { single<ModelApi> { api } }) { library ->
      runTest {
        block(library, api)
      }
    }
  }

  private suspend fun TestScope.openChat(
    library: LiveLibrary,
    connected: Boolean = true,
    chatId: Uuid? = null,
  ): Opened {
    val id = chatId ?: library.startedChat(connected = connected)
    val saved = SavedStateHandle()
    val chat = library.koin.get<ChatViewModel> { parametersOf(saved) }
    backgroundScope.launch(Dispatchers.Main) { chat.ui.collect {} }
    withContext(Dispatchers.Main) { chat.show(id) }
    val opened = Opened(chat, id, saved, library)
    opened.awaitUi { it.state.page?.chat?.id == id }
    return opened
  }

  @Test
  fun improvingADraftReplacesTheComposerOffersUndoAndUndoPutsTheDraftBack() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.act(MessageIntent.ImproveWriting)

    opened.awaitUi { it.work.improved }
    assertEquals("Hello, I ran quickly.", opened.draft)
    opened.assertSavedDraftBecomes("Hello, I ran quickly.")

    opened.act(MessageIntent.UndoImproveWriting)

    opened.awaitUi { !it.work.improved }
    assertEquals("helo i ran fast", opened.draft)
    opened.assertSavedDraftBecomes("helo i ran fast")
  }

  @Test
  fun firstEditEndsImproveWritingUndoAndKeepsEditedText() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.act(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }

    opened.type("Hello, I ran quickly!")

    opened.awaitUi { !it.work.improved }
    assertEquals("Hello, I ran quickly!", opened.draft)
  }

  @Test
  fun sendEndsImproveWritingUndo() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")
    api.enqueueReply("Nice pace!")

    opened.act(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }
    opened.awaitChatReleased()
    opened.awaitUi { it.state.page?.generating == false }

    opened.act(ChatIntent.Send)

    opened.awaitUi { !it.work.improved }
    assertEquals("", opened.draft)
    opened.stored { it.size >= 3 }
    opened.awaitUi { it.state.page?.generating == false }
  }

  @Test
  fun recallEndsImproveWritingUndoAndImproveWritingUndoClearsRecallBox() = withApi { library, api ->
    val opened = openChat(library)
    api.enqueueReply("First reply.")
    opened.type("First message")
    opened.act(ChatIntent.Send)
    val userMessage = opened.stored { it.size >= 3 }.first { it.role == MessageRole.User }
    opened.awaitChatReleased()
    opened.awaitUi { ui ->
      ui.state.page?.let { !it.generating && it.messages.last().text == "First reply." } == true
    }

    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")
    opened.act(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }
    opened.awaitChatReleased()

    opened.act(MessageIntent.Recall(userMessage.id))
    opened.awaitUi { !it.work.improved && it.work.recalled != null && it.state.page?.generating == false }
    assertEquals("First message", opened.draft)

    api.enqueueReply("First message, polished.")
    opened.act(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved && it.work.recalled == null }
    assertEquals("First message, polished.", opened.draft)
  }

  @Test
  fun leavingTheChatEndsImproveWritingUndo() = withApi { library, api ->
    val first = library.startedChat()
    val second = library.startedChat()
    val opened = openChat(library, chatId = first)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.act(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }

    opened.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second && !it.work.improved }

    opened.show(first)
    opened.awaitUi { it.state.page?.chat?.id == first }
    assertFalse(opened.chat.ui.value.work.improved)
    assertEquals("Hello, I ran quickly.", opened.draft)
  }

  @Test
  fun improvementFinishingWhileInAnotherChatShowsUndoBoxOnReturn() = withApi { library, api ->
    val first = library.startedChat()
    val second = library.startedChat()
    val opened = openChat(library, chatId = first)
    opened.type("helo i ran fast")
    val started = CompletableDeferred<Unit>()
    val finish = CompletableDeferred<Unit>()
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Hello, "))
        started.complete(Unit)
        finish.await()
        emit(ModelEvent.TextDelta("I ran quickly."))
        emit(ModelEvent.Finish(FinishReason.Completed))
      }
    }

    opened.act(MessageIntent.ImproveWriting)
    started.await()

    opened.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second }

    finish.complete(Unit)
    opened.improver.improvements.first { first !in it }
    assertFalse(opened.chat.ui.value.work.improved)

    opened.show(first)
    opened.awaitUi { it.state.page?.chat?.id == first && it.work.improved }
    assertEquals("Hello, I ran quickly.", opened.draft)
  }

  @Test
  fun improvementFailingWhileInAnotherChatShowsFailureNoteOnReturn() = withApi { library, api ->
    val first = library.startedChat()
    val second = library.startedChat()
    val opened = openChat(library, chatId = first)
    opened.type("keep this draft")
    val started = CompletableDeferred<Unit>()
    val fail = CompletableDeferred<Unit>()
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Partial"))
        started.complete(Unit)
        fail.await()
        emit(ModelEvent.Failed(ModelApiError.HostError(500, """{"error":{"message":"Host overloaded"}}""")))
      }
    }

    opened.act(MessageIntent.ImproveWriting)
    started.await()

    opened.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second }

    fail.complete(Unit)
    opened.improver.improvements.first { first !in it }
    assertNull(opened.chat.ui.value.note)

    opened.show(first)
    val note = assertIs<ChatNote.ImproveWritingFailed>(
      opened.awaitUi { it.state.page?.chat?.id == first && it.note is ChatNote.ImproveWritingFailed }.note,
    )
    assertNotNull(note.logId)
    assertEquals("keep this draft", opened.draft)
  }

  @Test
  fun stopDuringStreamingRestoresDraftAndKeepsDraftSavedWhileRunning() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("my original draft")
    val release = CompletableDeferred<Unit>()
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Partial improved "))
        release.await()
      }
    }

    opened.act(MessageIntent.ImproveWriting)
    opened.improver.improvements.first {
      (it[opened.id] as? LiveWritingImprovement.Writing)?.arrived == "Partial improved "
    }
    opened.awaitUi { it.state.page?.generating == true }
    while (opened.draft.let { it.isEmpty() || it == "my original draft" }) yield()
    assertEquals("Partial improved ", opened.draft)
    assertEquals("my original draft", opened.drafts.unsent.first()[opened.id])
    assertEquals("my original draft", opened.saved.get<String>(savedDraftKey(opened.id)))

    opened.act(ChatIntent.Stop)
    release.complete(Unit)

    opened.improver.improvements.first { opened.id !in it }
    assertEquals("my original draft", opened.draft)
    assertFalse(opened.chat.ui.value.work.improved)
    assertNull(opened.chat.ui.value.note)
  }

  @Test
  fun aFailureRestoresTheDraftShowsANoteWithLogAndRetryImprovesIt() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("fix this draft")
    api.enqueueFailure(ModelApiError.HostError(500, """{"error":{"message":"Host overloaded"}}"""))

    opened.act(MessageIntent.ImproveWriting)

    val note = assertIs<ChatNote.ImproveWritingFailed>(
      opened.awaitUi { it.note is ChatNote.ImproveWritingFailed }.note,
    )
    opened.awaitChatReleased()
    opened.awaitUi { it.state.page?.generating == false }
    assertNotNull(note.logId)
    assertEquals("fix this draft", opened.draft)
    assertFalse(opened.chat.ui.value.work.improved)

    api.enqueueReply("Fix this draft.")
    opened.act(MessageIntent.ImproveWriting)

    opened.awaitUi { it.work.improved }
    assertNull(opened.chat.ui.value.note)
    assertEquals("Fix this draft.", opened.draft)
  }

  @Test
  fun emptyDraftRunningGenerationAndNoConnectionBehaveAsSpecSays() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("   ")
    opened.act(MessageIntent.ImproveWriting)
    assertTrue(opened.improver.improvements.first().isEmpty())

    val releaseReply = CompletableDeferred<Unit>()
    val replyStarted = CompletableDeferred<Unit>()
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Thinking..."))
        replyStarted.complete(Unit)
        releaseReply.await()
      }
    }
    val replies = library.koin.get<ReplyWriter>()
    assertIs<ReplyStartResult.Started>(replies.send(opened.id, "Hello"))
    replyStarted.await()
    replies.replies.first { it[opened.id] is LiveReply.Writing }
    opened.awaitUi { it.state.page?.generating == true }
    opened.type("draft while reply runs")

    opened.act(MessageIntent.ImproveWriting)
    assertTrue(opened.improver.improvements.first().isEmpty())

    replies.stop(opened.id)
    releaseReply.complete(Unit)
    opened.awaitUi { it.state.page?.generating == false }

    val disconnected = openChat(library, connected = false)
    disconnected.type("draft without connection")
    disconnected.act(MessageIntent.ImproveWriting)
    disconnected.awaitUi { it.note is ChatNote.ImproveWritingNoConnection }
    assertEquals("draft without connection", disconnected.draft)
  }

  @Test
  fun lockedKeysAskForPassphraseThenRunImproveWriting() = withApi(keychain = NoKeychain) { library, api ->
    library.protectWithPassphrase(PASSPHRASE)
    library.created("Work", KeyInput.Entered("sk-made-up"))
    val chatId = library.startedChat(connected = true)
    library.restart()
    library.needKeys()

    val opened = openChat(library, chatId = chatId)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.act(MessageIntent.ImproveWriting)

    opened.awaitUi { it.ask is ChatAsk.Unlock }
    opened.act(ChatIntent.Passphrase(PassphraseIntent.Type(SecretText(PASSPHRASE))))
    opened.act(ChatIntent.Passphrase(PassphraseIntent.Submit))

    opened.awaitUi { it.ask == null && it.work.improved }
    assertEquals("Hello, I ran quickly.", opened.draft)
  }

  @Test
  fun missingKeysShowImproveWritingKeysMissingNote() = withApi { library, _ ->
    library.created("Work", KeyInput.Entered("sk-made-up"))
    val chatId = library.startedChat(connected = true)
    library.loseTheDeviceKeysetFile()
    library.restart()
    library.needKeys()

    val opened = openChat(library, chatId = chatId)
    opened.type("helo i ran fast")

    opened.act(MessageIntent.ImproveWriting)

    val note = assertIs<ChatNote.ImproveWritingKeysMissing>(
      opened.awaitUi { it.note is ChatNote.ImproveWritingKeysMissing }.note,
    )
    assertEquals("Work", note.connection.fields.name)
    assertEquals("helo i ran fast", opened.draft)
  }

  @Test
  fun unreadableKeysShowImproveWritingKeysUnreadableNote() = withApi { library, _ ->
    library.created("Work", KeyInput.Entered("sk-made-up"))
    val chatId = library.startedChat(connected = true)
    library.damageDeviceKeyset()
    library.restart()
    library.needKeys()

    val opened = openChat(library, chatId = chatId)
    opened.type("helo i ran fast")

    opened.act(MessageIntent.ImproveWriting)

    val note = assertIs<ChatNote.ImproveWritingKeysUnreadable>(
      opened.awaitUi { it.note is ChatNote.ImproveWritingKeysUnreadable }.note,
    )
    assertEquals("Work", note.connection.fields.name)
    assertEquals("helo i ran fast", opened.draft)
  }
}
