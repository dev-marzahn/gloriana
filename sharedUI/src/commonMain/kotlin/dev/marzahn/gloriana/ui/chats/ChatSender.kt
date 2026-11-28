package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyStarts
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings_not_changed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
}

private fun interface ChatStart {
  suspend fun start(): ReplyStartResult
}

internal class ChatSender(
  private val chats: ChatRepository,
  private val replies: ReplyStarts,
  private val connections: ConnectionRepository,
  private val drafts: ChatDrafts,
  private val prompts: ChatPrompts,
  private val scope: CoroutineScope,
  unlockFlow: (UnlockPromptSlot) -> UnlockFlow,
) {
  private val unlocking = unlockFlow(
    object : UnlockPromptSlot {
      override val prompt: UnlockPrompt?
        get() = when (val open = prompts.ask.value) {
          is ChatAsk.Unlock -> open.prompt
          ChatAsk.PickConnectionToSend, ChatAsk.NoConnectionYet, is ChatAsk.ConfirmDelete, null -> null
        }

      override fun show(prompt: UnlockPrompt?) {
        prompts.ask.value = prompt?.let(ChatAsk::Unlock)
      }
    },
  )
  private var afterUnlock: ChatStart? = null
  private var afterConnectionPicked: ChatStart? = null

  fun send(page: ChatPage) {
    val id = page.chat.id
    val sendable = drafts.current(id).isNotBlank() && !page.writing && page.canGoOn
    when {
      !sendable -> Unit
      page.chat.connectionId == null -> askForConnection(sending(id))
      else -> begin(sending(id))
    }
  }

  fun change(chatId: Uuid, kind: PickerKind, picked: Uuid) {
    scope.launch { changed(chatId, kind.change(picked)) }
  }

  fun sendWith(chatId: Uuid, connectionId: Uuid) {
    prompts.ask.value = null
    val pending = afterConnectionPicked ?: return
    afterConnectionPicked = null
    scope.launch {
      if (changed(chatId, PickerKind.Connection.change(connectionId))) begin(pending)
    }
  }

  private suspend fun changed(chatId: Uuid, change: ChatSettingChange): Boolean =
    when (chats.change(chatId, change)) {
      ChatChangeResult.Changed -> true
      ChatChangeResult.ChatGone -> false
      ChatChangeResult.PickedGone, ChatChangeResult.Failed -> {
        prompts.notChanged()
        false
      }
    }

  fun retry(chatId: Uuid) = begin { replies.retry(chatId) }

  fun passphrase(intent: PassphraseIntent) = unlocking.on(intent) { afterUnlock?.let(::begin) }

  private fun askForConnection(then: ChatStart) {
    afterConnectionPicked = then
    scope.launch {
      val none = connections.connections().first().isEmpty()
      prompts.ask.value = if (none) ChatAsk.NoConnectionYet else ChatAsk.PickConnectionToSend
    }
  }

  fun forgetPending() {
    afterUnlock = null
    afterConnectionPicked = null
  }

  private fun sending(id: Uuid) = ChatStart {
    val text = drafts.current(id)
    if (text.isBlank()) return@ChatStart ReplyStartResult.NothingToSend
    drafts.clear(id)
    withContext(NonCancellable) {
      replies.send(id, text).also {
        if (it !is ReplyStartResult.Started && it != ReplyStartResult.ChatGone) drafts.putBack(id, text)
      }
    }
  }

  private fun begin(start: ChatStart) {
    forgetPending()
    prompts.note.value = null
    scope.launch {
      when (val result = start.start()) {
        is ReplyStartResult.Started, ReplyStartResult.ReplyRunning, ReplyStartResult.ChatGone,
        ReplyStartResult.CharacterGone, ReplyStartResult.NothingToRetry, ReplyStartResult.NothingToSend,
        -> Unit
        ReplyStartResult.NoConnection -> askForConnection(start)
        is ReplyStartResult.KeysNotReady -> keysNotReady(start, result)
        ReplyStartResult.StorageFull -> prompts.note.value = ChatNote.StorageFull
        ReplyStartResult.PersonaGone, ReplyStartResult.PresetGone, ReplyStartResult.PresetUnreadable,
        ReplyStartResult.ConnectionGone, ReplyStartResult.ConnectionUnreadable, ReplyStartResult.Failed,
        -> prompts.note.value = ChatNote.Failed
      }
    }
  }

  private fun keysNotReady(start: ChatStart, result: ReplyStartResult.KeysNotReady) {
    val error = result.error
    prompts.note.value = when {
      error is ModelApiError.KeysMissing -> ChatNote.KeysMissing(result.connection)
      error is ModelApiError.KeysNotOpened && error.why == KeysBlocked.Locked -> {
        afterUnlock = start
        unlocking.open { prompts.ask.value = ChatAsk.Unlock(it) }
        null
      }
      error is ModelApiError.KeysNotOpened -> ChatNote.KeysUnreadable(result.connection, error.why)
      else -> ChatNote.Failed
    }
  }
}
