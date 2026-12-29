package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookChange
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_gone
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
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
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface ChatAsk {
  data object PickConnectionToSend : ChatAsk

  data object NoConnectionYet : ChatAsk

  data class ConfirmDelete(val busy: Boolean) : ChatAsk

  data class Unlock(val prompt: UnlockPrompt) : ChatAsk

  data class Rename(val saving: Boolean = false, val failure: RenameFailure? = null) : ChatAsk

  data class DeleteMessages(
    val ids: Set<Uuid>,
    val swipes: Int,
    val takesWriting: Boolean,
    val fromSelection: Boolean,
    val busy: Boolean = false,
  ) : ChatAsk

  data object DiscardEdit : ChatAsk

  data class DrawMessage(val messageId: Uuid, val saving: Boolean = false) : ChatAsk
}

enum class RenameFailure { StorageFull, Failed }

data class ChatUi(
  val state: ChatPageState,
  val note: ChatNote?,
  val ask: ChatAsk?,
  val work: MessageWorkUi,
) {
  internal fun withOpeningHeader(header: ChatHeaderPreview?): ChatUi =
    if (state is ChatPageState.Loading && header != null) copy(state = ChatPageState.Loading(header)) else this
}

sealed interface ChatIntent {
  sealed interface OnPage : ChatIntent

  data object Send : OnPage

  sealed interface ConnectionAnswer : ChatIntent

  data class SendWith(val connectionId: Uuid) : ConnectionAnswer

  data object Retry : OnPage

  data object Stop : ChatIntent

  sealed interface Picking : OnPage

  data class Change(val kind: PickerKind, val id: Uuid) : Picking

  data class ChangeLorebook(val id: Uuid, val change: LorebookChange) : Picking

  data object ForgetLorebookFailure : Picking

  data class Export(val target: SaveTarget) : OnPage

  data object AskToDelete : OnPage

  data object ConfirmDelete : OnPage

  data object RetryDelete : OnPage

  sealed interface Renaming : OnPage

  data object AskToRename : Renaming

  data class Rename(val typed: String) : Renaming

  data object DismissAsk : ChatIntent

  data class CreateConnection(val form: ConnectionRoute.New) : ConnectionAnswer

  data class ConnectionFormClosed(val form: ConnectionRoute.New) : ConnectionAnswer

  data object DismissNote : ChatIntent

  data class Passphrase(val intent: PassphraseIntent) : ChatIntent

  data object RetryLoading : ChatIntent

  data class KeepStandingPanel(val open: Boolean) : ChatIntent

  sealed interface Summary : OnPage

  data object TrySummaryNow : Summary

  data object DismissSummaryFailure : Summary

  data object DismissPresetSummaryWarning : Summary

  sealed interface Display : OnPage

  sealed interface DrawWrite : Display

  data class SetChatTierOverride(val tier: RenderingTier?) : DrawWrite

  data class SetChatScriptsAllowed(val allowed: Boolean) : DrawWrite

  class RunChatScripts(val onComplete: (Boolean) -> Unit) : DrawWrite

  class SetBlockOpen(val kind: BlockKind, val open: Boolean, val onSaved: (Long?) -> Unit = {}) : Display
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel internal constructor(
  private val shown: ShownChat,
  pages: ChatPageSource,
  private val sender: ChatSender,
  private val work: MessageWork,
  private val settings: ChatSettingsWork,
  private val summary: ChatSummaryActions,
) : ViewModel(shown.scope, shown) {
  private val pageReads = StoredReads.states<ChatPageState>(ChatPageState.Loading(), ChatPageState.CouldNotLoad)
  private val closedChat = MutableStateFlow<Uuid?>(null)

  val focusComposer: SharedFlow<Unit> = shown.focusComposer

  val forked: Flow<Uuid> = work.changes.forked

  val closed: StateFlow<Uuid?> = closedChat.asStateFlow()

  val awaitedConnectionForm: StateFlow<ConnectionRoute.New?> =
    sender.awaitedConnectionForm.stateIn(viewModelScope, WhileCollected, null)

  val standingPanelOpen: StateFlow<Boolean> = settings.panelOpen.stateIn(viewModelScope, WhileCollected, false)

  val ui: StateFlow<ChatUi> = shown.id.filterNotNull().flatMapLatest { id ->
    val page = pageReads.follow(id) { pages.of(id) }.steps().onEach { if (it.wentAway) wentAway(id) }.map { it.now }
    combine(page, shown.note, shown.ask, settings.exportNote(id), work.ui) { state, note, ask, exportNote, work ->
      ChatUi(state, note ?: exportNote, ask, work)
    }
  }.stateIn(viewModelScope, WhileCollected, ChatUi(ChatPageState.Loading(), null, null, MessageWorkUi.Idle))

  fun show(id: Uuid) {
    if (shown.shows(id)) return
    sender.forgetPending()
    shown.show(id)
    work.show(id)
  }

  val losesEditsOnLeave: Boolean get() = work.edits.losesEditsOnLeave

  fun leaveEditThen(go: () -> Unit) = work.edits.leaveEditThen(go)

  fun on(intent: ChatIntent) {
    val id = shown.id.value ?: return
    when (intent) {
      is ChatIntent.OnPage -> withPage { onPage(it, intent) }
      is MessageIntent -> withPage { work.on(it, intent) }
      is ChatIntent.ConnectionAnswer ->
        sender.answerConnection(id, intent, connectionBefore = ui.value.state.page?.chat?.connectionId)
      ChatIntent.Stop -> sender.stop(id)
      ChatIntent.DismissAsk -> dismissAsk()
      ChatIntent.DismissNote -> settings.dismissNote(id)
      is ChatIntent.Passphrase -> sender.passphrase(intent.intent)
      ChatIntent.RetryLoading -> pageReads.retry()
      is ChatIntent.KeepStandingPanel -> settings.keepPanel(intent.open)
    }
  }

  private inline fun withPage(act: (ChatPage) -> Unit) {
    ui.value.state.page?.let(act)
  }

  private fun onPage(page: ChatPage, intent: ChatIntent.OnPage) {
    when (intent) {
      ChatIntent.Send -> work.beforeSend { sender.send(page) }
      ChatIntent.Retry -> sender.retry(page)
      is ChatIntent.Picking -> settings.pick(page, intent)
      is ChatIntent.Renaming -> settings.rename(page, intent)
      is ChatIntent.Summary -> viewModelScope.launch { summary.on(page, intent) }
      is ChatIntent.Display -> work.changes.onDisplay(page, intent)
      is ChatIntent.Export -> settings.export(page, intent.target)
      ChatIntent.AskToDelete -> settings.askToDelete(page)
      ChatIntent.ConfirmDelete -> settings.confirmDelete(page)
      ChatIntent.RetryDelete -> settings.retryDelete(page)
    }
  }

  private fun dismissAsk() {
    when (val open = shown.ask.value) {
      is ChatAsk.ConfirmDelete -> if (!open.busy) shown.ask.value = null
      is ChatAsk.Rename -> if (!open.saving) shown.ask.value = null
      is ChatAsk.DeleteMessages -> if (!open.busy) shown.ask.value = null
      is ChatAsk.DrawMessage -> if (!open.saving) shown.ask.value = null
      ChatAsk.DiscardEdit -> work.edits.keepEditing()
      is ChatAsk.Unlock -> sender.passphrase(PassphraseIntent.Cancel)
      ChatAsk.NoConnectionYet, ChatAsk.PickConnectionToSend -> {
        sender.forgetPending()
        shown.ask.value = null
      }
      null -> Unit
    }
  }

  private suspend fun wentAway(id: Uuid) {
    shown.forgetDraft(id)
    closedChat.value = id
    if (!settings.deletedHere(id)) shown.say(getString(Res.string.chat_gone))
  }
}

internal data class PageStep(val before: ChatPageState, val now: ChatPageState) {
  val wentAway: Boolean get() = before != ChatPageState.Gone && now == ChatPageState.Gone
}

internal fun Flow<ChatPageState>.steps(): Flow<PageStep> =
  runningFold(PageStep(ChatPageState.Loading(), ChatPageState.Loading())) { step, now -> PageStep(step.now, now) }
    .drop(1)
