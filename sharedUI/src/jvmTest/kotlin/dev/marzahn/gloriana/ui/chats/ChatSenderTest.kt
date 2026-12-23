package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyStarts
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

private class ScriptedStarts : ReplyStarts {
  val sent = mutableListOf<String>()
  val answer = CompletableDeferred<ReplyStartResult>()

  override suspend fun send(chatId: Uuid, text: String): ReplyStartResult {
    sent += text
    return answer.await()
  }

  override suspend fun retry(chatId: Uuid): ReplyStartResult = ReplyStartResult.NothingToRetry
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSenderTest {
  private val job = SupervisorJob()
  private val scope = CoroutineScope(job + UnconfinedTestDispatcher())
  private val drafts = ChatDrafts()
  private val prompts = ChatPrompts(AppMessages())
  private val starts = ScriptedStarts()

  private inline fun <T> sending(block: (LiveLibrary) -> T): T = LiveLibrary.use { library ->
    try {
      block(library)
    } finally {
      job.stopBeforeItsDatabaseCloses()
    }
  }

  private fun LiveLibrary.sender(): ChatSender {
    val keyUnlock = ChatKeyUnlock(prompts) { slot ->
      UnlockFlow(koin.get(), koin.get<KeysUnlock>()::holding, scope, slot)
    }
    return ChatSender(koin.get(), starts, koin.get(), drafts, prompts, keyUnlock, scope)
  }

  private suspend fun LiveLibrary.page(id: Uuid): ChatPage = withTimeout(WAIT_MILLIS) {
    assertIs<ChatPageState.Shown>(koin.get<ChatPageSource>().of(id).first { it is ChatPageState.Shown }).page
  }

  private suspend fun settled() = withTimeout(WAIT_MILLIS) {
    generateSequence { job.children.firstOrNull() }.forEach { it.join() }
  }

  private fun typed(id: Uuid, text: String) = drafts.field(id).setTextAndPlaceCursorAtEnd(text)

  private suspend fun LiveLibrary.sendAfterPickingAConnection(draftWhilePicking: String): Uuid {
    val id = startedChat(connected = false)
    val picked = connections().single().id
    val sender = sender()
    typed(id, "Hi")
    sender.send(page(id))
    settled()
    assertEquals(ChatAsk.PickConnectionToSend, prompts.ask.value)
    typed(id, draftWhilePicking)
    sender.sendWith(id, picked)
    settled()
    assertEquals(picked, koin.get<ChatRepository>().chat(id).first()?.connectionId)
    return id
  }

  @Test
  fun aDraftEmptiedToBlankWhileTheConnectionIsPickedIsNotSent() = sending { library ->
    runBlocking {
      starts.answer.complete(ReplyStartResult.Started(Uuid.random()))
      library.sendAfterPickingAConnection(draftWhilePicking = "  ")
      assertEquals(emptyList(), starts.sent)
    }
  }

  @Test
  fun aBlankDraftIsNotSentAndStaysInTheField() = sending { library ->
    runBlocking {
      starts.answer.complete(ReplyStartResult.Started(Uuid.random()))
      val id = library.startedChat()
      typed(id, "  ")
      library.sender().send(library.page(id))
      settled()
      assertEquals(emptyList(), starts.sent)
      assertEquals("  ", drafts.current(id))
    }
  }

  @Test
  fun aBlankDraftOnAChatWithNoConnectionAsksForNone() = sending { library ->
    runBlocking {
      val id = library.startedChat(connected = false)
      typed(id, "  ")
      library.sender().send(library.page(id))
      settled()
      assertEquals(null, prompts.ask.value)
      assertEquals(emptyList(), starts.sent)
    }
  }

  @Test
  fun aBlankSendKeepsTheNoteThatIsShowing() = sending { library ->
    runBlocking {
      val id = library.startedChat()
      prompts.note.value = ChatNote.StorageFull
      typed(id, "  ")
      library.sender().send(library.page(id))
      settled()
      assertEquals(ChatNote.StorageFull, prompts.note.value)
    }
  }

  @Test
  fun aDraftChangedWhileTheConnectionIsPickedIsSentAsItIsThen() = sending { library ->
    runBlocking {
      starts.answer.complete(ReplyStartResult.Started(Uuid.random()))
      val id = library.sendAfterPickingAConnection(draftWhilePicking = "Hello")
      assertEquals(listOf("Hello"), starts.sent)
      assertEquals("", drafts.current(id))
    }
  }

  @Test
  fun aStartedSendKeepsOnlyWhatWasTypedWhileItStarted() = sending { library ->
    runBlocking {
      val id = library.startedChat()
      val sender = library.sender()
      typed(id, "Hi")
      sender.send(library.page(id))
      assertEquals("", drafts.current(id))
      typed(id, "And then")
      starts.answer.complete(ReplyStartResult.Started(Uuid.random()))
      settled()
      assertEquals(listOf("Hi"), starts.sent)
      assertEquals("And then", drafts.current(id))
    }
  }

  @Test
  fun aRefusedSendPutsItsTextBackBeforeWhatWasTypedWhileItStarted() = sending { library ->
    runBlocking {
      val id = library.startedChat()
      val sender = library.sender()
      typed(id, "Hi")
      sender.send(library.page(id))
      typed(id, " and then")
      starts.answer.complete(ReplyStartResult.Failed)
      settled()
      assertEquals("Hi and then", drafts.current(id))
      assertEquals(ChatNote.Failed, prompts.note.value)
    }
  }

  @Test
  fun aSendCancelledWhileItStartsAndThenRefusedPutsItsTextBack() = sending { library ->
    runBlocking {
      val id = library.sendCancelledWhileItStarts()
      starts.answer.complete(ReplyStartResult.Failed)
      settled()
      assertEquals("Hi", drafts.current(id))
    }
  }

  @Test
  fun aSendCancelledWhileItStartsAndThenStartedLeavesTheFieldEmpty() = sending { library ->
    runBlocking {
      val id = library.sendCancelledWhileItStarts()
      starts.answer.complete(ReplyStartResult.Started(Uuid.random()))
      settled()
      assertEquals("", drafts.current(id))
    }
  }

  private suspend fun LiveLibrary.sendCancelledWhileItStarts(): Uuid {
    val id = startedChat()
    val sender = sender()
    typed(id, "Hi")
    sender.send(page(id))
    assertEquals("", drafts.current(id))
    job.cancelChildren()
    assertEquals(listOf("Hi"), starts.sent)
    return id
  }

  @Test
  fun aSendRefusedBecauseTheChatIsGonePutsNothingBack() = sending { library ->
    runBlocking {
      val id = library.startedChat()
      val sender = library.sender()
      typed(id, "Hi")
      sender.send(library.page(id))
      drafts.forget(id)
      starts.answer.complete(ReplyStartResult.ChatGone)
      settled()
      assertEquals(false, drafts.holds(id))
    }
  }
}
