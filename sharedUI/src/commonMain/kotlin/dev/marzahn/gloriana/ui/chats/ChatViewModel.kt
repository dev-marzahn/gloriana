package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.fork.ChatFork
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.MessageRemovals
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.writing.WritingImprover
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookEdits
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookChange
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

  data class SendWith(val connectionId: Uuid) : ChatIntent

  data object Retry : OnPage

  data object Stop : ChatIntent

  data class Change(val kind: PickerKind, val id: Uuid) : OnPage

  sealed interface Lorebooks : OnPage

  data class ChangeLorebook(val id: Uuid, val change: LorebookChange) : Lorebooks

  data object ForgetLorebookFailure : Lorebooks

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
class ChatViewModel(
  private val chats: ChatRepository,
  private val replies: ReplyWriter,
  private val drafts: ChatDrafts,
  private val exports: ChatExports,
  private val messages: AppMessages,
  private val panel: ChatPanelChoice,
  private val lorebooks: ChatLorebookEdits,
  private val dismissals: SummaryWarningDismissals,
  private val summaryScheduler: SummaryScheduler,
  private val tierOverrides: TierOverrideRepository,
  private val chatScriptsAllowed: ChatScriptsAllowed,
  private val blockStates: BlockStateRepository,
  private val problems: ProblemLog,
  pages: ChatPageSource,
  chatFork: ChatFork,
  messageActions: MessageActions,
  removals: MessageRemovals,
  impersonations: ImpersonationWriter,
  writingImprover: WritingImprover,
  connections: ConnectionRepository,
  vault: KeyVault,
  keys: KeysUnlock,
  saved: SavedStateHandle,
) : ViewModel() {
  private val blockWrites = Mutex()
  private val showing = MutableStateFlow<Uuid?>(null)
  private val pageReads = StoredReads.states<ChatPageState>(ChatPageState.Loading(), ChatPageState.CouldNotLoad)
  private val savedDrafts = SavedDrafts(drafts, saved, viewModelScope).also(::addCloseable)
  private val prompts = ChatPrompts(messages)
  private val closedChat = MutableStateFlow<Uuid?>(null)
  private val renamer = ChatRenamer(chats, prompts, viewModelScope)
  private val keyUnlock = ChatKeyUnlock(prompts) { slot ->
    UnlockFlow(vault, keys::holding, viewModelScope, slot)
  }
  private val sender = ChatSender(chats, replies, connections, drafts, prompts, keyUnlock, viewModelScope)
  private val deletion = ChatDeletion(replies, prompts, messages, viewModelScope)
  private val work =
    MessageWork(
      messageActions,
      removals,
      replies,
      chatFork,
      tierOverrides,
      chatScriptsAllowed,
      impersonations,
      writingImprover,
      drafts,
      prompts,
      sender,
      keyUnlock,
      shownChat = showing::value,
      viewModelScope,
    )

  val focusComposer: SharedFlow<Unit> = work.focusComposer

  val forked: Flow<Uuid> = work.forked

  val closed: StateFlow<Uuid?> = closedChat.asStateFlow()

  val awaitedConnectionForm: StateFlow<ConnectionRoute.New?> =
    sender.awaitedConnectionForm.stateIn(viewModelScope, WhileCollected, null)

  val standingPanelOpen: StateFlow<Boolean> = panel.open.stateIn(viewModelScope, WhileCollected, false)

  val ui: StateFlow<ChatUi> = showing.filterNotNull().flatMapLatest { id ->
    val page = pageReads.follow(id) { pages.of(id) }.steps().onEach { if (it.wentAway) wentAway(id) }.map { it.now }
    combine(page, prompts.note, prompts.ask, exports.runs.state(id), work.ui) { state, note, ask, export, work ->
      ChatUi(state, note ?: export.asNote(), ask, work)
    }
  }.stateIn(viewModelScope, WhileCollected, ChatUi(ChatPageState.Loading(), null, null, MessageWorkUi.Idle))

  fun show(id: Uuid) {
    if (showing.value == id) return
    prompts.clear()
    sender.forgetPending()
    work.show(id)
    savedDrafts.follow(id)
    showing.value = id
  }

  val losesEditsOnLeave: Boolean get() = work.edits.losesEditsOnLeave

  fun leaveEditThen(go: () -> Unit) = work.edits.leaveEditThen(go)

  fun on(intent: ChatIntent) {
    val id = showing.value ?: return
    when (intent) {
      is ChatIntent.OnPage -> onPage(intent)
      is MessageIntent -> ui.value.state.page?.let { work.on(it, intent) }
      is ChatIntent.SendWith -> sender.sendWith(id, intent.connectionId)
      ChatIntent.Stop -> replies.stop(id)
      ChatIntent.DismissAsk -> dismissAsk()
      is ChatIntent.CreateConnection ->
        sender.awaitCreatedConnection(id, intent.form, ui.value.state.page?.chat?.connectionId)
      is ChatIntent.ConnectionFormClosed -> sender.connectionFormClosed(id, intent.form)
      ChatIntent.DismissNote -> dismissNote(id)
      is ChatIntent.Passphrase -> keyUnlock.passphrase(intent.intent)
      ChatIntent.RetryLoading -> pageReads.retry()
      is ChatIntent.KeepStandingPanel -> viewModelScope.launch { panel.keep(intent.open) }
    }
  }

  private fun onPage(intent: ChatIntent.OnPage) {
    val page = ui.value.state.page ?: return
    val id = page.chat.id
    when {
      intent == ChatIntent.Send -> work.beforeSend { sender.send(page) }
      intent == ChatIntent.Retry -> sender.generate(page) { replies.retry(id) }
      intent is ChatIntent.Change -> sender.change(id, intent.kind, intent.id)
      intent is ChatIntent.Lorebooks -> onLorebooks(page, intent)
      intent is ChatIntent.Renaming -> renamer.on(page, intent)
      intent is ChatIntent.Summary -> onSummary(page, intent)
      intent is ChatIntent.Display -> onDisplay(page, intent)
      page.writing -> Unit
      intent is ChatIntent.Export -> export(id, intent.target)
      intent == ChatIntent.AskToDelete -> deletion.ask()
      intent == ChatIntent.ConfirmDelete -> deletion.confirm(page)
      intent == ChatIntent.RetryDelete -> deletion.retry(page)
    }
  }

  private fun onLorebooks(page: ChatPage, intent: ChatIntent.Lorebooks) {
    when (intent) {
      is ChatIntent.ChangeLorebook ->
        page.lorebooks.named(intent.id)?.let { lorebooks.make(page.chat.id, it, intent.change) }
      ChatIntent.ForgetLorebookFailure -> lorebooks.forgetFailure(page.chat.id)
    }
  }

  private fun onSummary(page: ChatPage, intent: ChatIntent.Summary) {
    val id = page.chat.id
    when (intent) {
      ChatIntent.TrySummaryNow -> viewModelScope.launch { summaryScheduler.onMessageSaved(id) }
      ChatIntent.DismissSummaryFailure ->
        page.summary.shownFailure?.let { dismissals.dismissFailure(id, it.id) }
      ChatIntent.DismissPresetSummaryWarning ->
        page.summary.presetLeftOut?.let { dismissals.dismissPreset(id, it.occurrenceId) }
    }
  }

  private fun onDisplay(page: ChatPage, intent: ChatIntent.Display) {
    when (intent) {
      is ChatIntent.DrawWrite -> work.drawOverrides.onDisplay(page, intent)
      is ChatIntent.SetBlockOpen -> viewModelScope.launch {
        val revision = failingAs<Long?>({
          problems.record("Block state could not be saved", it)
          null
        }) {
          blockWrites.withLock { blockStates.setOpen(page.chat.id, intent.kind, intent.open) }
        }
        intent.onSaved(revision)
      }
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

  private fun dismissAsk() {
    when (val open = prompts.ask.value) {
      is ChatAsk.ConfirmDelete -> if (!open.busy) prompts.ask.value = null
      is ChatAsk.Rename -> if (!open.saving) prompts.ask.value = null
      is ChatAsk.DeleteMessages -> if (!open.busy) prompts.ask.value = null
      is ChatAsk.DrawMessage -> if (!open.saving) prompts.ask.value = null
      ChatAsk.DiscardEdit -> work.edits.keepEditing()
      is ChatAsk.Unlock -> keyUnlock.passphrase(PassphraseIntent.Cancel)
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
    if (deletion.deletedHere != id) messages.show(AppMessage(getString(Res.string.chat_gone)))
  }
}

internal data class PageStep(val before: ChatPageState, val now: ChatPageState) {
  val wentAway: Boolean get() = before != ChatPageState.Gone && now == ChatPageState.Gone
}

internal fun Flow<ChatPageState>.steps(): Flow<PageStep> =
  runningFold(PageStep(ChatPageState.Loading(), ChatPageState.Loading())) { step, now -> PageStep(step.now, now) }
    .drop(1)

private fun ExportState?.asNote(): ChatNote? = when (this) {
  is ExportState.NotSaved -> ChatNote.NotExported(this)
  is ExportState.Running, null -> null
}
