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
import dev.marzahn.gloriana.ui.testing.hostSaying
import dev.marzahn.gloriana.ui.testing.MemoryKeychain
import dev.marzahn.gloriana.ui.testing.NoKeychain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val PASSPHRASE = "correct horse"
private val SAVED_DRAFT_TIMEOUT = 5.seconds
private val GENERATED_DRAFT_TIMEOUT = 45.seconds

private fun reply(text: String): List<ModelEvent> =
  listOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))

private class ScriptedModelApi : ModelApi {
  private val handlers = ArrayDeque<(List<PromptSection>, Connection) -> Flow<ModelEvent>>()

  fun enqueue(handler: (List<PromptSection>, Connection) -> Flow<ModelEvent>) {
    handlers.addLast(handler)
  }

  fun enqueueReply(text: String) = enqueue { _, _ -> reply(text).asFlow() }

  fun enqueueHeld(events: List<ModelEvent>): CompletableDeferred<Unit> {
    val release = CompletableDeferred<Unit>()
    enqueue { _, _ ->
      flow {
        release.await()
        events.forEach { emit(it) }
      }
    }
    return release
  }

  override fun reply(sections: List<PromptSection>, connection: Connection): Flow<ModelEvent> =
    handlers.removeFirst()(sections, connection)
}

class ComposerImprovementTest {
  private class Opened(
    val chat: ChatViewModel,
    val id: Uuid,
    val saved: SavedStateHandle,
    val library: LiveLibrary,
  ) {
    val drafts: ChatDrafts get() = library.koin.get()
    val improver: WritingImprover get() = library.koin.get()

    fun type(text: String) {
      drafts.field(id).setTextAndPlaceCursorAtEnd(text)
      Snapshot.sendApplyNotifications()
    }

    suspend fun awaitUi(until: (ChatUi) -> Boolean): ChatUi = chat.ui.first(until)

    suspend fun awaitGenerating(generating: Boolean) = awaitUi { it.state.page?.generating == generating }

    suspend fun generateUntilPageShowsItEnded(intent: ChatIntent, api: ScriptedModelApi, events: List<ModelEvent>) {
      val release = api.enqueueHeld(events)
      chat.on(intent)
      awaitGenerating(true)
      release.complete(Unit)
      awaitGenerating(false)
    }

    suspend fun awaitDraft(expected: String) =
      assertBecomes("Draft", expected, GENERATED_DRAFT_TIMEOUT) { draft }

    suspend fun awaitUnsent(expected: String) =
      assertBecomes("Unsent draft", expected, GENERATED_DRAFT_TIMEOUT) { drafts.unsent.first()[id] }

    suspend fun assertSavedDraftBecomes(expected: String) {
      Snapshot.sendApplyNotifications()
      assertBecomes("Saved draft", expected, SAVED_DRAFT_TIMEOUT) { saved.get<String>(savedDraftKey(id)) }
    }

    private suspend fun assertBecomes(
      name: String,
      expected: String,
      timeout: Duration,
      read: suspend () -> String?,
    ) {
      var last: String? = null
      withTimeoutOrNull(timeout) {
        last = read()
        while (last != expected) {
          yield()
          last = read()
        }
      }
      assertEquals(expected, last, "$name after waiting up to $timeout")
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
        withContext(Dispatchers.Main) { block(library, api) }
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
    val chat = library.viewModel<ChatViewModel> { parametersOf(saved) }
    backgroundScope.launch(Dispatchers.Main) { chat.ui.collect {} }
    chat.show(id)
    val opened = Opened(chat, id, saved, library)
    opened.awaitUi { it.state.page?.chat?.id == id }
    return opened
  }

  @Test
  fun improvingADraftReplacesTheComposerOffersUndoAndUndoPutsTheDraftBack() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.chat.on(MessageIntent.ImproveWriting)

    opened.awaitUi { it.work.improved }
    assertEquals("Hello, I ran quickly.", opened.draft)
    opened.assertSavedDraftBecomes("Hello, I ran quickly.")

    opened.chat.on(MessageIntent.UndoImproveWriting)

    opened.awaitUi { !it.work.improved }
    assertEquals("helo i ran fast", opened.draft)
    opened.assertSavedDraftBecomes("helo i ran fast")
  }

  @Test
  fun firstEditEndsImproveWritingUndoAndKeepsEditedText() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    api.enqueueReply("Hello, I ran quickly.")

    opened.chat.on(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }

    opened.type("Hello, I ran quickly!")

    opened.awaitUi { !it.work.improved }
    assertEquals("Hello, I ran quickly!", opened.draft)
  }

  @Test
  fun sendEndsImproveWritingUndo() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("helo i ran fast")
    opened.generateUntilPageShowsItEnded(MessageIntent.ImproveWriting, api, reply("Hello, I ran quickly."))
    opened.awaitUi { it.work.improved }
    api.enqueueReply("Nice pace!")

    opened.chat.on(ChatIntent.Send)

    opened.awaitUi { !it.work.improved }
    assertEquals("", opened.draft)
    opened.stored { it.size >= 3 }
    opened.awaitGenerating(false)
  }

  @Test
  fun recallEndsImproveWritingUndoAndImproveWritingUndoClearsRecallBox() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("First message")
    opened.generateUntilPageShowsItEnded(ChatIntent.Send, api, reply("First reply."))
    val userMessage = opened.stored { it.size >= 3 }.first { it.role == MessageRole.User }
    opened.awaitUi { it.state.page?.messages?.last()?.text == "First reply." }

    opened.type("helo i ran fast")
    opened.generateUntilPageShowsItEnded(MessageIntent.ImproveWriting, api, reply("Hello, I ran quickly."))
    opened.awaitUi { it.work.improved }

    opened.chat.on(MessageIntent.Recall(userMessage.id))
    opened.awaitUi { !it.work.improved && it.work.recalled != null && it.state.page?.generating == false }
    assertEquals("First message", opened.draft)

    api.enqueueReply("First message, polished.")
    opened.chat.on(MessageIntent.ImproveWriting)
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

    opened.chat.on(MessageIntent.ImproveWriting)
    opened.awaitUi { it.work.improved }

    opened.chat.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second && !it.work.improved }

    opened.chat.show(first)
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

    opened.chat.on(MessageIntent.ImproveWriting)
    started.await()

    opened.chat.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second }

    finish.complete(Unit)
    opened.awaitUnsent("Hello, I ran quickly.")
    assertFalse(opened.chat.ui.value.work.improved)

    opened.chat.show(first)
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
        val said = hostSaying("Host overloaded")
        emit(ModelEvent.Failed(ModelApiError.HostError(500, said)))
      }
    }

    opened.chat.on(MessageIntent.ImproveWriting)
    started.await()
    opened.awaitDraft("Partial")

    opened.chat.show(second)
    opened.awaitUi { it.state.page?.chat?.id == second }

    fail.complete(Unit)
    opened.awaitDraft("keep this draft")
    assertNull(opened.chat.ui.value.note)

    opened.chat.show(first)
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
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Partial improved "))
        awaitCancellation()
      }
    }

    opened.chat.on(MessageIntent.ImproveWriting)
    opened.improver.improvements.first {
      (it[opened.id] as? LiveWritingImprovement.Writing)?.arrived == "Partial improved "
    }
    opened.awaitGenerating(true)
    opened.awaitDraft("Partial improved ")
    assertEquals("my original draft", opened.drafts.unsent.first()[opened.id])
    assertEquals("my original draft", opened.saved.get<String>(savedDraftKey(opened.id)))

    opened.chat.on(ChatIntent.Stop)

    opened.awaitDraft("my original draft")
    opened.awaitGenerating(false)
    assertEquals("my original draft", opened.draft)
    assertFalse(opened.chat.ui.value.work.improved)
    assertNull(opened.chat.ui.value.note)
  }

  @Test
  fun aFailureRestoresTheDraftShowsANoteWithLogAndRetryImprovesIt() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("fix this draft")
    val overloaded = ModelApiError.HostError(500, hostSaying("Host overloaded"))

    opened.generateUntilPageShowsItEnded(MessageIntent.ImproveWriting, api, listOf(ModelEvent.Failed(overloaded)))

    val note = assertIs<ChatNote.ImproveWritingFailed>(
      opened.awaitUi { it.note is ChatNote.ImproveWritingFailed }.note,
    )
    assertNotNull(note.logId)
    assertEquals("fix this draft", opened.draft)
    assertFalse(opened.chat.ui.value.work.improved)

    api.enqueueReply("Fix this draft.")
    opened.chat.on(MessageIntent.ImproveWriting)

    opened.awaitUi { it.work.improved }
    assertNull(opened.chat.ui.value.note)
    assertEquals("Fix this draft.", opened.draft)
  }

  @Test
  fun emptyDraftRunningGenerationAndNoConnectionBehaveAsSpecSays() = withApi { library, api ->
    val opened = openChat(library)
    opened.type("   ")
    opened.chat.on(MessageIntent.ImproveWriting)
    assertTrue(opened.improver.improvements.first().isEmpty())

    val replyStarted = CompletableDeferred<Unit>()
    api.enqueue { _, _ ->
      flow {
        emit(ModelEvent.TextDelta("Thinking..."))
        replyStarted.complete(Unit)
        awaitCancellation()
      }
    }
    val replies = library.koin.get<ReplyWriter>()
    assertIs<ReplyStartResult.Started>(replies.send(opened.id, "Hello"))
    replyStarted.await()
    replies.replies.first { it[opened.id] is LiveReply.Writing }
    opened.awaitGenerating(true)
    opened.type("draft while reply runs")

    opened.chat.on(MessageIntent.ImproveWriting)
    assertTrue(opened.improver.improvements.first().isEmpty())

    replies.stop(opened.id)
    opened.awaitGenerating(false)

    val disconnected = openChat(library, connected = false)
    disconnected.type("draft without connection")
    disconnected.chat.on(MessageIntent.ImproveWriting)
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

    opened.chat.on(MessageIntent.ImproveWriting)

    opened.awaitUi { it.ask is ChatAsk.Unlock }
    opened.chat.on(ChatIntent.Passphrase(PassphraseIntent.Type(SecretText(PASSPHRASE))))
    opened.chat.on(ChatIntent.Passphrase(PassphraseIntent.Submit))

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

    opened.chat.on(MessageIntent.ImproveWriting)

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

    opened.chat.on(MessageIntent.ImproveWriting)

    val note = assertIs<ChatNote.ImproveWritingKeysUnreadable>(
      opened.awaitUi { it.note is ChatNote.ImproveWritingKeysUnreadable }.note,
    )
    assertEquals("Work", note.connection.fields.name)
    assertEquals("helo i ran fast", opened.draft)
  }
}
