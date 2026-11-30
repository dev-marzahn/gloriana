package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.generation.ReplyDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_gone
import dev.marzahn.gloriana.ui.resources.delete_chat_done
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface ChatAsk {
  data object PickConnectionToSend : ChatAsk

  data object NoConnectionYet : ChatAsk

  data class ConfirmDelete(val busy: Boolean) : ChatAsk

  data class Unlock(val prompt: UnlockPrompt) : ChatAsk

  data class Rename(val saving: Boolean = false, val failure: RenameFailure? = null) : ChatAsk
}

enum class RenameFailure { StorageFull, Failed }

data class ChatUi(
  val state: ChatPageState,
  val note: ChatNote?,
  val ask: ChatAsk?,
)

sealed interface ChatIntent {
  sealed interface OnPage : ChatIntent

  data object Send : OnPage

  data class SendWith(val connectionId: Uuid) : ChatIntent

  data object Retry : ChatIntent

  data object Stop : ChatIntent

  data class Change(val kind: PickerKind, val id: Uuid) : ChatIntent

  data class Export(val target: SaveTarget) : OnPage

  data object AskToDelete : OnPage

  data object ConfirmDelete : OnPage

  data object RetryDelete : OnPage

  sealed interface Renaming : OnPage

  data object AskToRename : Renaming

  data class Rename(val typed: String) : Renaming

  data object DismissAsk : ChatIntent

  data class CreateConnection(val form: ConnectionRoute.New) : ChatIntent

  data class ConnectionFormClosed(val form: ConnectionRoute.New) : ChatIntent

  data object DismissNote : ChatIntent

  data class Passphrase(val intent: PassphraseIntent) : ChatIntent

  data object RetryLoading : ChatIntent

  data class KeepStandingPanel(val open: Boolean) : ChatIntent
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
  private val chats: ChatRepository,
  private val replies: ReplyWriter,
  private val drafts: ChatDrafts,
  private val exports: ChatExports,
  private val messages: AppMessages,
  private val panel: ChatPanelChoice,
  pages: ChatPageSource,
  connections: ConnectionRepository,
  vault: KeyVault,
  keys: KeysUnlock,
  saved: SavedStateHandle,
) : ViewModel() {
  private val showing = MutableStateFlow<Showing?>(null)
  private val savedDrafts = SavedDrafts(drafts, saved, viewModelScope).also(::addCloseable)
  private val deletedHere = MutableStateFlow<Uuid?>(null)
  private val prompts = ChatPrompts(messages)
  private val closedChat = MutableStateFlow<Uuid?>(null)
  private val renamer = ChatRenamer(chats, prompts, viewModelScope)
  private val sender = ChatSender(chats, replies, connections, drafts, prompts, viewModelScope) { slot ->
    UnlockFlow(vault, keys::holding, viewModelScope, slot)
  }

  val closed: StateFlow<Uuid?> = closedChat.asStateFlow()

  val awaitedConnectionForm: StateFlow<ConnectionRoute.New?> =
    sender.awaitedConnectionForm.stateIn(viewModelScope, WhileCollected, null)

  val standingPanelOpen: StateFlow<Boolean> = panel.open.stateIn(viewModelScope, WhileCollected, false)

  val ui: StateFlow<ChatUi> = showing.filterNotNull().flatMapLatest { (id) ->
    val page = pages.of(id).steps().onEach { if (it.wentAway) wentAway(id) }.map { it.now }
    combine(page, prompts.note, prompts.ask, exports.runs.state(id)) { state, note, ask, export ->
      ChatUi(state, note ?: export.asNote(), ask)
    }
  }.stateIn(viewModelScope, WhileCollected, ChatUi(ChatPageState.Loading, null, null))

  fun show(id: Uuid) {
    if (showing.value?.id == id) return
    prompts.clear()
    sender.forgetPending()
    savedDrafts.follow(id)
    showing.value = Showing(id)
  }

  fun on(intent: ChatIntent) {
    val id = showing.value?.id ?: return
    when (intent) {
      is ChatIntent.OnPage -> onPage(intent)
      is ChatIntent.SendWith -> sender.sendWith(id, intent.connectionId)
      ChatIntent.Retry -> sender.retry(id)
      ChatIntent.Stop -> replies.stop(id)
      is ChatIntent.Change -> sender.change(id, intent.kind, intent.id)
      ChatIntent.DismissAsk -> dismissAsk()
      is ChatIntent.CreateConnection ->
        sender.awaitCreatedConnection(id, intent.form, ui.value.state.page?.chat?.connectionId)
      is ChatIntent.ConnectionFormClosed -> sender.connectionFormClosed(id, intent.form)
      ChatIntent.DismissNote -> dismissNote(id)
      is ChatIntent.Passphrase -> sender.passphrase(intent.intent)
      ChatIntent.RetryLoading -> showing.update { it?.copy(attempt = it.attempt + 1) }
      is ChatIntent.KeepStandingPanel -> viewModelScope.launch { panel.keep(intent.open) }
    }
  }

  private fun onPage(intent: ChatIntent.OnPage) {
    val page = ui.value.state.page ?: return
    when {
      intent == ChatIntent.Send -> sender.send(page)
      intent is ChatIntent.Renaming -> renamer.on(page, intent)
      page.writing -> Unit
      intent is ChatIntent.Export -> export(page.chat.id, intent.target)
      intent == ChatIntent.AskToDelete -> prompts.ask.value = ChatAsk.ConfirmDelete(busy = false)
      intent == ChatIntent.ConfirmDelete -> confirmDelete(page)
      intent == ChatIntent.RetryDelete -> retryDelete(page)
    }
  }

  private fun export(id: Uuid, target: SaveTarget) {
    prompts.note.value = null
    exports.runs.dismiss(id)
    exports.start(id, target)
  }

  private fun dismissNote(id: Uuid) {
    prompts.note.value = null
    exports.runs.dismiss(id)
  }

  private fun confirmDelete(page: ChatPage) {
    if (prompts.ask.value != ChatAsk.ConfirmDelete(busy = false)) return
    prompts.ask.value = ChatAsk.ConfirmDelete(busy = true)
    delete(page)
  }

  private fun retryDelete(page: ChatPage) {
    if (prompts.note.value != ChatNote.NotDeleted) return
    prompts.note.value = null
    delete(page)
  }

  private fun delete(page: ChatPage) {
    viewModelScope.launch {
      val result = replies.delete(page.chat.id)
      prompts.ask.update { open -> open.takeUnless { it is ChatAsk.ConfirmDelete } }
      when (result) {
        ReplyDeleteResult.ReplyRunning -> prompts.note.value = ChatNote.NotDeleted
        is ReplyDeleteResult.Done -> deleted(page, result.result)
      }
    }
  }

  private suspend fun deleted(page: ChatPage, result: ChatDeleteResult) {
    when (result) {
      ChatDeleteResult.Deleted, ChatDeleteResult.Gone -> {
        deletedHere.value = page.chat.id
        messages.show(AppMessage(getString(Res.string.delete_chat_done, page.name)))
      }
      ChatDeleteResult.Failed -> prompts.note.value = ChatNote.NotDeleted
    }
  }

  private fun dismissAsk() {
    when (val open = prompts.ask.value) {
      is ChatAsk.ConfirmDelete -> if (!open.busy) prompts.ask.value = null
      is ChatAsk.Rename -> if (!open.saving) prompts.ask.value = null
      is ChatAsk.Unlock -> sender.passphrase(PassphraseIntent.Cancel)
      ChatAsk.NoConnectionYet, ChatAsk.PickConnectionToSend -> {
        sender.forgetPending()
        prompts.ask.value = null
      }
      null -> Unit
    }
  }

  private suspend fun wentAway(id: Uuid) {
    savedDrafts.forget(id)
    closedChat.value = id
    if (deletedHere.value != id) messages.show(AppMessage(getString(Res.string.chat_gone)))
  }
}

private data class Showing(val id: Uuid, val attempt: Int = 0)

internal data class PageStep(val before: ChatPageState, val now: ChatPageState) {
  val wentAway: Boolean get() = before != ChatPageState.Gone && now == ChatPageState.Gone
}

internal fun Flow<ChatPageState>.steps(): Flow<PageStep> =
  runningFold(PageStep(ChatPageState.Loading, ChatPageState.Loading)) { step, now -> PageStep(step.now, now) }.drop(1)

private fun ExportState?.asNote(): ChatNote? = when (this) {
  is ExportState.NotSaved -> ChatNote.NotExported(this)
  is ExportState.Running, null -> null
}
