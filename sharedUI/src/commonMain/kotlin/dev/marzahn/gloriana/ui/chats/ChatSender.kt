package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyStarts
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings_not_changed
import dev.marzahn.gloriana.ui.resources.fork_done
import dev.marzahn.gloriana.ui.resources.fork_done_without_reply
import dev.marzahn.gloriana.ui.resources.message_copied
import dev.marzahn.gloriana.ui.resources.messages_copied
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

class ChatPrompts(private val messages: AppMessages) {
  val note = MutableStateFlow<ChatNote?>(null)
  val ask = MutableStateFlow<ChatAsk?>(null)

  fun clear() {
    note.value = null
    ask.value = null
  }

  suspend fun notChanged() = messages.show(AppMessage(getString(Res.string.chat_settings_not_changed)))

  suspend fun copied(what: CopiedText) {
    val said = when (what) {
      CopiedText.OneMessage, CopiedText.Link -> getString(Res.string.message_copied)
      is CopiedText.Selection -> getPluralString(Res.plurals.messages_copied, what.count, what.count)
    }
    messages.show(AppMessage(said))
  }

  suspend fun forked(title: String, leftOutGenerating: Boolean) {
    val resource = if (leftOutGenerating) Res.string.fork_done_without_reply else Res.string.fork_done
    messages.show(AppMessage(getString(resource, title)))
  }
}

internal fun interface ChatStart {
  val sendsNothing: Boolean get() = false

  suspend fun start(): ReplyStartResult
}

internal class KeysNotReadyNotes(
  val missing: (Connection) -> ChatNote,
  val unreadable: (Connection, KeysBlocked) -> ChatNote,
  val other: ChatNote,
)

internal class ChatKeyUnlock(
  private val prompts: ChatPrompts,
  unlockFlow: (UnlockPromptSlot) -> UnlockFlow,
) {
  private val unlocking = unlockFlow(
    object : UnlockPromptSlot {
      override val prompt: UnlockPrompt?
        get() = (prompts.ask.value as? ChatAsk.Unlock)?.prompt

      override fun show(prompt: UnlockPrompt?) {
        prompts.ask.value = prompt?.let(ChatAsk::Unlock)
      }
    },
  )
  private var afterUnlock: (() -> Unit)? = null

  fun passphrase(intent: PassphraseIntent) = unlocking.on(intent) {
    val then = afterUnlock
    afterUnlock = null
    then?.invoke()
  }

  fun notReady(
    connection: Connection,
    error: ModelApiError,
    notes: KeysNotReadyNotes,
    afterUnlock: () -> Unit,
  ) {
    prompts.note.value = when {
      error is ModelApiError.KeysMissing -> notes.missing(connection)
      error is ModelApiError.KeysNotOpened && error.why == KeysBlocked.Locked -> {
        this.afterUnlock = afterUnlock
        unlocking.open { prompts.ask.value = ChatAsk.Unlock(it) }
        null
      }
      error is ModelApiError.KeysNotOpened -> notes.unreadable(connection, error.why)
      else -> notes.other
    }
  }

  fun forgetPending() {
    afterUnlock = null
  }
}

private val ReplyKeysNotReadyNotes = KeysNotReadyNotes(
  missing = ChatNote::KeysMissing,
  unreadable = ChatNote::KeysUnreadable,
  other = ChatNote.Failed,
)

private class DraftSend(private val drafts: ChatDrafts, private val id: Uuid, private val replies: ReplyStarts) :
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

private class CreatedConnectionWait(
  val start: ChatStart,
  val form: ConnectionRoute.New,
  val connectionBefore: Uuid?,
  val watching: Job,
)

private fun Uuid?.isNewSince(before: Uuid?) = this != null && this != before

private class CreatedConnectionWaits(
  private val chats: ChatRepository,
  private val scope: CoroutineScope,
  private val begin: (ChatStart) -> Unit,
) {
  private val held = MutableStateFlow<CreatedConnectionWait?>(null)

  val awaitedForm: Flow<ConnectionRoute.New?> = held.map { it?.form }

  fun await(start: ChatStart, chatId: Uuid, form: ConnectionRoute.New, connectionBefore: Uuid?) {
    drop()
    val watching = scope.launch(start = CoroutineStart.LAZY) {
      chats.chat(chatId).first { it?.connectionId.isNewSince(connectionBefore) }
      take(form)?.let { begin(it.start) }
    }
    held.value = CreatedConnectionWait(start, form, connectionBefore, watching)
    watching.start()
  }

  fun formClosed(chatId: Uuid, form: ConnectionRoute.New) {
    val wait = held.value?.takeIf { it.form == form } ?: return
    wait.watching.cancel()
    scope.launch {
      val connection = chats.chat(chatId).first()?.connectionId
      val taken = take(form) ?: return@launch
      if (connection.isNewSince(taken.connectionBefore)) begin(taken.start)
    }
  }

  fun drop() {
    held.value?.watching?.cancel()
    held.value = null
  }

  private fun take(form: ConnectionRoute.New): CreatedConnectionWait? =
    held.value?.takeIf { it.form == form }?.also { held.value = null }
}

private suspend fun ChatRepository.changed(chatId: Uuid, change: ChatSettingChange, prompts: ChatPrompts): Boolean =
  when (change(chatId, change)) {
    ChatChangeResult.Changed -> true
    ChatChangeResult.ChatGone -> false
    ChatChangeResult.PickedGone, ChatChangeResult.Failed -> {
      prompts.notChanged()
      false
    }
  }

internal class ChatSender(
  private val chats: ChatRepository,
  private val replies: ReplyStarts,
  private val connections: ConnectionRepository,
  private val drafts: ChatDrafts,
  private val prompts: ChatPrompts,
  private val keyUnlock: ChatKeyUnlock,
  private val scope: CoroutineScope,
) {
  private var afterConnectionPicked: ChatStart? = null
  private val afterConnectionCreated = CreatedConnectionWaits(chats, scope, ::begin)

  val awaitedConnectionForm: Flow<ConnectionRoute.New?> get() = afterConnectionCreated.awaitedForm

  fun send(page: ChatPage) = generate(page, DraftSend(drafts, page.chat.id, replies))

  fun generate(page: ChatPage, start: ChatStart) {
    when {
      page.generating || !page.canGoOn -> Unit
      page.chat.connectionId == null -> askForConnection(start)
      else -> begin(start)
    }
  }

  fun change(chatId: Uuid, kind: PickerKind, picked: Uuid) {
    afterConnectionCreated.drop()
    scope.launch { chats.changed(chatId, kind.change(picked), prompts) }
  }

  fun sendWith(chatId: Uuid, connectionId: Uuid) {
    prompts.ask.value = null
    val pending = afterConnectionPicked ?: return
    afterConnectionPicked = null
    scope.launch {
      if (chats.changed(chatId, PickerKind.Connection.change(connectionId), prompts)) begin(pending)
    }
  }

  fun awaitCreatedConnection(chatId: Uuid, form: ConnectionRoute.New, connectionBefore: Uuid?) {
    prompts.ask.value = null
    val start = afterConnectionPicked ?: return
    afterConnectionPicked = null
    afterConnectionCreated.await(start, chatId, form, connectionBefore)
  }

  fun connectionFormClosed(chatId: Uuid, form: ConnectionRoute.New) = afterConnectionCreated.formClosed(chatId, form)

  private fun askForConnection(then: ChatStart) {
    if (then.sendsNothing) return
    afterConnectionPicked = then
    scope.launch {
      val none = connections.connections().first().isEmpty()
      prompts.ask.value = if (none) ChatAsk.NoConnectionYet else ChatAsk.PickConnectionToSend
    }
  }

  fun forgetPending() {
    keyUnlock.forgetPending()
    afterConnectionPicked = null
    afterConnectionCreated.drop()
  }

  private fun begin(start: ChatStart) {
    if (start.sendsNothing) return
    forgetPending()
    prompts.note.value = null
    scope.launch {
      when (val result = start.start()) {
        is ReplyStartResult.Started, ReplyStartResult.ReplyRunning, ReplyStartResult.ChatGone,
        ReplyStartResult.CharacterGone, ReplyStartResult.NothingToRetry, ReplyStartResult.NothingToSend,
        ReplyStartResult.Impersonating, ReplyStartResult.MessageNotLive,
        -> Unit
        ReplyStartResult.NoConnection -> askForConnection(start)
        is ReplyStartResult.KeysNotReady ->
          keyUnlock.notReady(result.connection, result.error, ReplyKeysNotReadyNotes) { begin(start) }
        ReplyStartResult.StorageFull -> prompts.note.value = ChatNote.StorageFull
        ReplyStartResult.CharacterUnreadable, ReplyStartResult.PersonaGone, ReplyStartResult.PresetGone,
        ReplyStartResult.PresetUnreadable,
        ReplyStartResult.ConnectionGone, ReplyStartResult.ConnectionUnreadable, ReplyStartResult.Failed,
        -> prompts.note.value = ChatNote.Failed
      }
    }
  }
}
