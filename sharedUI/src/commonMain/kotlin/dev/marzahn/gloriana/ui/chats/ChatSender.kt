package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyRequests
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal fun interface ChatStart {
  val sendsNothing: Boolean get() = false

  suspend fun start(): ReplyStartResult
}

internal class KeysNotReadyNotes(
  val missing: (Connection) -> ChatNote,
  val unreadable: (Connection, KeysBlocked) -> ChatNote,
  val other: ChatNote,
)

internal class ChatKeyUnlock(private val shown: ShownChat, vault: KeyVault, keys: KeysUnlock) {
  private val unlocking = UnlockFlow(
    vault,
    keys::holding,
    shown.scope,
    object : UnlockPromptSlot {
      override val prompt: UnlockPrompt?
        get() = (shown.ask.value as? ChatAsk.Unlock)?.prompt

      override fun show(prompt: UnlockPrompt?) {
        shown.ask.value = prompt?.let(ChatAsk::Unlock)
      }
    },
  )
  private val afterUnlock = PendingAnswer(shown.scope)

  fun passphrase(intent: PassphraseIntent) = unlocking.on(intent) { afterUnlock.take()?.invoke() }

  fun notReady(
    connection: Connection,
    error: ModelApiError,
    notes: KeysNotReadyNotes,
    then: () -> Unit,
  ) {
    shown.note.value = when {
      error is ModelApiError.KeysMissing -> notes.missing(connection)
      error is ModelApiError.KeysNotOpened && error.why == KeysBlocked.Locked -> {
        askToUnlock(then)
        null
      }
      error is ModelApiError.KeysNotOpened -> notes.unreadable(connection, error.why)
      else -> notes.other
    }
  }

  private fun askToUnlock(then: () -> Unit) = afterUnlock.ask(then) {
    shown.onceNothingIsAsked { unlocking.open { shown.ask.value = ChatAsk.Unlock(it) } }
  }

  fun forgetPending() = afterUnlock.forget()
}

private val ReplyKeysNotReadyNotes = KeysNotReadyNotes(
  missing = ChatNote::KeysMissing,
  unreadable = ChatNote::KeysUnreadable,
  other = ChatNote.Failed,
)

private class DraftSend(private val drafts: ChatDrafts, private val id: Uuid, private val replies: ReplyRequests) :
  ChatStart {
  override val sendsNothing: Boolean get() = drafts.current(id).isBlank()

  override suspend fun start(): ReplyStartResult {
    val text = drafts.current(id)
    if (text.isBlank()) return ReplyStartResult.NothingToSend
    drafts.clear(id)
    return withContext(NonCancellable) {
      replies.send(id, text).also {
        if (it !is ReplyStartResult.Started && it != ReplyStartResult.ChatGone) drafts.putBack(id, text)
      }
    }
  }
}

internal class ChatSender(
  private val replies: ReplyRequests,
  private val drafts: ChatDrafts,
  private val shown: ShownChat,
  private val keyUnlock: ChatKeyUnlock,
  private val picks: ChatPicks,
) {
  val awaitedConnectionForm: Flow<ConnectionRoute.New?> = picks.awaitedConnectionForm

  fun send(page: ChatPage) = generate(page, DraftSend(drafts, page.chat.id, replies))

  fun retry(page: ChatPage) = generate(page) { replies.retry(page.chat.id) }

  fun swipe(page: ChatPage, messageId: Uuid) = generate(page) { replies.swipe(page.chat.id, messageId) }

  fun continueMessage(page: ChatPage, messageId: Uuid) =
    generate(page) { replies.continueMessage(page.chat.id, messageId) }

  fun stop(chatId: Uuid) = replies.stop(chatId)

  fun passphrase(intent: PassphraseIntent) = keyUnlock.passphrase(intent)

  fun answerConnection(chatId: Uuid, answer: ChatIntent.ConnectionAnswer, connectionBefore: Uuid?) =
    picks.answer(chatId, answer, connectionBefore)

  fun generate(page: ChatPage, start: ChatStart) {
    when {
      page.generating || !page.canGoOn -> Unit
      page.chat.connectionId == null -> askForConnection(start)
      else -> begin(start)
    }
  }

  fun forgetPending() {
    keyUnlock.forgetPending()
    picks.forgetPending()
  }

  private fun askForConnection(start: ChatStart) {
    if (!start.sendsNothing) picks.askForConnection { begin(start) }
  }

  private fun begin(start: ChatStart) {
    if (start.sendsNothing) return
    forgetPending()
    shown.note.value = null
    shown.scope.launch {
      when (val result = start.start()) {
        is ReplyStartResult.Started, ReplyStartResult.ReplyRunning, ReplyStartResult.ChatGone,
        ReplyStartResult.CharacterGone, ReplyStartResult.NothingToRetry, ReplyStartResult.NothingToSend,
        ReplyStartResult.Impersonating, ReplyStartResult.MessageNotLive,
        -> Unit
        ReplyStartResult.NoConnection -> askForConnection(start)
        is ReplyStartResult.KeysNotReady ->
          keyUnlock.notReady(result.connection, result.error, ReplyKeysNotReadyNotes) { begin(start) }
        ReplyStartResult.StorageFull -> shown.note.value = ChatNote.StorageFull
        ReplyStartResult.CharacterUnreadable, ReplyStartResult.PersonaGone, ReplyStartResult.PresetGone,
        ReplyStartResult.PresetUnreadable,
        ReplyStartResult.ConnectionGone, ReplyStartResult.ConnectionUnreadable, ReplyStartResult.Failed,
        -> shown.note.value = ChatNote.Failed
      }
    }
  }
}
