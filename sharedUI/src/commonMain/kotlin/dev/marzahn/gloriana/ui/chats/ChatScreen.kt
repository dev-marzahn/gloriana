package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.ui.characters.openCharacterFromChat
import dev.marzahn.gloriana.ui.components.ClearFocusWhen
import dev.marzahn.gloriana.ui.components.ModalPanel
import dev.marzahn.gloriana.ui.components.ModalSidePanel
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.StandingSidePanel
import dev.marzahn.gloriana.ui.components.sidePanelStands
import dev.marzahn.gloriana.ui.connections.AfterSave
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.connections.openConnection
import dev.marzahn.gloriana.ui.connections.openConnectionFromChat
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.contextlog.openContextLog
import dev.marzahn.gloriana.ui.contextlog.openContextLogs
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebookChange
import dev.marzahn.gloriana.ui.lorebooks.openLorebookFromChat
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalScreenInsets
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.personas.openPersonaFromChat
import dev.marzahn.gloriana.ui.presets.openPreset
import dev.marzahn.gloriana.ui.presets.openPresetFromChat
import dev.marzahn.gloriana.ui.regexscripts.openRegexSetFromChat
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_not_loaded
import dev.marzahn.gloriana.ui.resources.chat_not_loaded_detail
import dev.marzahn.gloriana.ui.resources.discard_edit_quitting_name
import dev.marzahn.gloriana.ui.resources.discard_edit_text
import dev.marzahn.gloriana.ui.resources.discard_edit_title
import dev.marzahn.gloriana.ui.settings.shortcuts.openShortcutButtons
import dev.marzahn.gloriana.ui.settings.summary.openSummarySettings
import dev.marzahn.gloriana.ui.settings.writing.openWritingSettingsFromChat
import dev.marzahn.gloriana.ui.summary.openSummary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val ColumnMaxWidth = 700.dp

class ChatScreenActions(
  val header: HeaderActions,
  val messages: BubbleActions,
  val composer: ComposerActions,
  val notes: NoteActions,
  val panel: (standing: Boolean) -> PanelActions,
  val asks: AskActions,
  val onRetryLoading: () -> Unit,
  val onOpenRegexSet: (Uuid) -> Unit = {},
) {
  fun beforeEverySend(first: () -> Unit) = ChatScreenActions(
    header,
    messages,
    composer.beforeSend(first),
    notes,
    panel,
    asks.beforeSendWith(first),
    onRetryLoading,
    onOpenRegexSet,
  )
}

class PanelPlace(val standingOpen: Boolean, val modalOpen: Boolean, val subpage: PanelSubpage?) {
  val showsLorebooks: Boolean
    get() = (standingOpen || modalOpen) &&
      (subpage == PanelSubpage.Lorebooks || subpage == PanelSubpage.AttachingLorebook)
}

@Stable
class PanelControl(
  private val keepStanding: (Boolean) -> Unit,
  modalOpen: Boolean = false,
  subpage: PanelSubpage? = null,
) {
  var modalOpen by mutableStateOf(modalOpen)
    private set
  var subpage by mutableStateOf(subpage)

  fun open(standing: Boolean) {
    subpage = null
    if (standing) keepStanding(true) else modalOpen = true
  }

  fun close(standing: Boolean) {
    subpage = null
    if (standing) keepStanding(false) else modalOpen = false
  }

  companion object {
    private const val MODAL_OPEN = "modalOpen"
    private const val SUBPAGE = "subpage"

    fun saver(keepStanding: (Boolean) -> Unit): Saver<PanelControl, Any> = mapSaver(
      save = { mapOf(MODAL_OPEN to it.modalOpen, SUBPAGE to it.subpage?.key) },
      restore = { kept ->
        PanelControl(keepStanding, kept[MODAL_OPEN] as Boolean, (kept[SUBPAGE] as String?)?.let(PanelSubpage::of))
      },
    )
  }
}

private class ChatNavigation(
  val onBack: () -> Unit,
  val onOpenNew: (ConnectionRoute.New) -> Unit,
  val onOpenConnection: (Uuid) -> Unit,
  val newConnectionForm: () -> ConnectionRoute.New,
  val onExport: () -> Unit,
  val onOpenCharacter: (Uuid) -> Unit,
  val onAddShortcuts: () -> Unit,
  val onOpenContextLogs: () -> Unit,
  val onOpenLog: (Uuid) -> Unit,
  val onOpenSummary: () -> Unit,
  val onOpenSummarySettings: () -> Unit,
  val onOpenWritingSettings: () -> Unit,
  val onOpenPreset: (Uuid) -> Unit,
  val onOpenRegexSet: (Uuid) -> Unit,
  val onOpenItem: (PickerKind, Uuid) -> Unit,
  val onOpenLorebook: (Uuid) -> Unit,
  val leaving: (() -> Unit) -> Unit,
) {
  companion object {
    fun of(
      id: Uuid,
      navigator: ShellNavigator,
      ids: IdFactory,
      leaving: (() -> Unit) -> Unit,
      onExport: () -> Unit,
    ) = ChatNavigation(
      onBack = { navigator.pop(Destination.Chats) },
      onOpenNew = { route -> leaving { navigator.openConnection(route) } },
      onOpenConnection = { connectionId -> leaving { navigator.openConnectionFromChat(connectionId) } },
      newConnectionForm = {
        ConnectionRoute.New(NewConnectionStart.FromNothing, Opening.fresh(ids), AfterSave.UseInChat(id))
      },
      onExport = onExport,
      onOpenCharacter = { characterId -> leaving { navigator.openCharacterFromChat(characterId) } },
      onAddShortcuts = { leaving { navigator.openShortcutButtons() } },
      onOpenContextLogs = { leaving { navigator.openContextLogs(id) } },
      onOpenLog = { logId -> leaving { navigator.openContextLog(ContextLogRoute(id, logId, LogOpenedFrom.Chat)) } },
      onOpenSummary = { leaving { navigator.openSummary(id) } },
      onOpenSummarySettings = { leaving { navigator.openSummarySettings() } },
      onOpenWritingSettings = { leaving { navigator.openWritingSettingsFromChat() } },
      onOpenPreset = { presetId -> leaving { navigator.openPreset(presetId) } },
      onOpenRegexSet = { setId -> leaving { navigator.openRegexSetFromChat(setId) } },
      onOpenItem = { kind, itemId ->
        leaving {
          when (kind) {
            PickerKind.Persona -> navigator.openPersonaFromChat(itemId)
            PickerKind.Connection -> navigator.openConnectionFromChat(itemId)
            PickerKind.Preset -> navigator.openPresetFromChat(itemId)
          }
        }
      },
      onOpenLorebook = { lorebookId -> leaving { navigator.openLorebookFromChat(lorebookId) } },
      leaving = leaving,
    )
  }
}

@Composable
fun ChatScreen(route: ChatRoute, modifier: Modifier = Modifier, viewModel: ChatViewModel = koinViewModel()) {
  val id = route.chatId
  val navigator = LocalShellNavigator.current
  val exports: ChatExports = koinInject()
  val ids: IdFactory = koinInject()
  val drafts: ChatDrafts = koinInject()
  val regexSlot: ChatRegexPanelSlot = koinInject()
  val rendering = rememberMessageRendering()
  DisposableEffect(viewModel, id) {
    viewModel.show(id)
    exports.runs.pageShown(id)
    onDispose { exports.runs.pageHidden(id) }
  }
  LaunchedEffect(viewModel, id) {
    viewModel.closed.first { it == id }
    navigator.closeWithoutAsking(Destination.Chats, ChatRoute(id))
  }
  LaunchedEffect(viewModel, id) {
    viewModel.forked.collect { forkedId -> navigator.pickChat(forkedId) }
  }
  val awaitedForm by viewModel.awaitedConnectionForm.collectAsStateWithLifecycle()
  AwaitedConnectionFormWatch(awaitedForm, navigator) { viewModel.on(ChatIntent.ConnectionFormClosed(it)) }
  val draft = remember(id) { drafts.field(id) }
  val shortcuts by rememberShortcutButtons()
  val ui by viewModel.ui.collectAsStateWithLifecycle()
  val standingOpen by viewModel.standingPanelOpen.collectAsStateWithLifecycle()
  val panel = rememberPanelControl { viewModel.on(ChatIntent.KeepStandingPanel(it)) }
  val saver = rememberFileSaver { viewModel.on(ChatIntent.Export(it)) }
  val title = ui.state.page?.chat?.title.orEmpty()
  val navigation = ChatNavigation.of(id, navigator, ids, viewModel::leaveEditThen) {
    saver.choose(proposedFileName(title, SavedFileType.Jsonl), SavedFileType.Jsonl)
  }
  GuardOpenEdit(id, ui.work.editing) { viewModel.on(MessageIntent.DiscardEdit) }
  val place = PanelPlace(standingOpen, panel.modalOpen, panel.subpage)
  LaunchedEffect(place.showsLorebooks) { viewModel.on(ChatIntent.ForgetLorebookFailure) }
  val input = ComposerInput(draft, shortcuts, viewModel.focusComposer)
  ChatContent(
    ui.withOpeningHeader(route.openingHeader),
    input,
    place,
    chatActions(viewModel::on, panel, navigation),
    rememberChatTimes(),
    modifier,
    rendering = rendering,
    regexSlot = regexSlot,
  )
}

@Composable
private fun GuardOpenEdit(id: Uuid, editing: MessageEdit?, discard: () -> Unit) {
  val title = stringResource(Res.string.discard_edit_title)
  val message = stringResource(Res.string.discard_edit_text)
  val name = stringResource(Res.string.discard_edit_quitting_name)
  GuardUnsavedChanges(ChatRoute(id)) {
    editing?.takeIf { it.changed }?.let { UnsavedPage(title, message, name, discard) }
  }
}

@Composable
private fun rememberShortcutButtons(): State<List<ShortcutButton>> {
  val buttons: ShortcutButtons = koinInject()
  val shown = remember(buttons) { buttons.buttons.catch { emit(emptyList()) } }
  return shown.collectAsStateWithLifecycle(emptyList())
}

@Composable
private fun AwaitedConnectionFormWatch(
  awaited: ConnectionRoute.New?,
  navigator: ShellNavigator,
  onClose: (ConnectionRoute.New) -> Unit,
) {
  val closed by rememberUpdatedState(onClose)
  LaunchedEffect(awaited) {
    val form = awaited ?: return@LaunchedEffect
    snapshotFlow { form in navigator.stack(Destination.Settings) || navigator.pendingLeave != null }.first { !it }
    closed(form)
  }
}

@Composable
private fun rememberPanelControl(keepStanding: (Boolean) -> Unit): PanelControl {
  val keep by rememberUpdatedState(keepStanding)
  val stableKeep: (Boolean) -> Unit = remember { { keep(it) } }
  return rememberSaveable(saver = PanelControl.saver(stableKeep)) { PanelControl(stableKeep) }
}

private fun panelActions(
  on: (ChatIntent) -> Unit,
  panel: PanelControl,
  navigation: ChatNavigation,
  standing: Boolean,
) = PanelActions(
  onOpen = { panel.open(standing) },
  onClose = { panel.close(standing) },
  onShow = { subpage -> navigation.leaving { panel.subpage = subpage } },
  onPick = { kind, id -> on(ChatIntent.Change(kind, id)) },
  onOpenItem = navigation.onOpenItem,
  onAttachLorebook = { id -> on(ChatIntent.ChangeLorebook(id, LorebookChange.Attach)) },
  onDetachLorebook = { id -> on(ChatIntent.ChangeLorebook(id, LorebookChange.Detach)) },
  onOpenLorebook = navigation.onOpenLorebook,
  onRename = { on(ChatIntent.AskToRename) },
  onOpenSummary = navigation.onOpenSummary,
  onOpenContextLogs = navigation.onOpenContextLogs,
  onExport = navigation.onExport,
  onDelete = { on(ChatIntent.AskToDelete) },
  onOpenCharacter = { characterId ->
    panel.close(standing)
    navigation.onOpenCharacter(characterId)
  },
  onSetChatTierOverride = { tier -> on(ChatIntent.SetChatTierOverride(tier)) },
  onSetChatScriptsAllowed = { allowed -> on(ChatIntent.SetChatScriptsAllowed(allowed)) },
)

private fun chatActions(on: (ChatIntent) -> Unit, panel: PanelControl, navigation: ChatNavigation): ChatScreenActions {
  return ChatScreenActions(
    header = HeaderActions(
      onBack = navigation.onBack,
      onTogglePanel = { standing, opens -> if (opens) panel.open(standing) else panel.close(standing) },
    ),
    messages = BubbleActions(
      { on(ChatIntent.Retry) },
      navigation.onOpenConnection,
      on,
      navigation.onOpenLog,
      navigation.onOpenSummary,
      onRunChatScripts = { on(ChatIntent.RunChatScripts) },
      onSetBlockOpen = { kind, open -> on(ChatIntent.SetBlockOpen(kind, open)) },
    ),
    composer = ComposerActions(
      onSend = { on(ChatIntent.Send) },
      onStop = { on(ChatIntent.Stop) },
      onAddShortcuts = navigation.onAddShortcuts,
      onImpersonate = { on(MessageIntent.Impersonate) },
      beforeInsert = navigation.leaving,
      onImproveWriting = { on(MessageIntent.ImproveWriting) },
    ),
    notes = NoteActions(
      onDismiss = { on(ChatIntent.DismissNote) },
      onOpenConnection = navigation.onOpenConnection,
      onOpenLog = navigation.onOpenLog,
      onExportAgain = navigation.onExport,
      onRetryDelete = { on(ChatIntent.RetryDelete) },
      onMessage = on,
      summary = SummaryNoteActions(
        onTryNow = { on(ChatIntent.TrySummaryNow) },
        onOpenSummarySettings = navigation.onOpenSummarySettings,
        onOpenLog = navigation.onOpenLog,
        onOpenPreset = navigation.onOpenPreset,
        onDismissFailure = { on(ChatIntent.DismissSummaryFailure) },
        onDismissPresetWarning = { on(ChatIntent.DismissPresetSummaryWarning) },
      ),
      onOpenWritingSettings = navigation.onOpenWritingSettings,
    ),
    panel = { standing -> panelActions(on, panel, navigation, standing) },
    asks = AskActions(
      onDismiss = { on(ChatIntent.DismissAsk) },
      onSendWith = { on(ChatIntent.SendWith(it)) },
      onCreateConnection = {
        val form = navigation.newConnectionForm()
        on(ChatIntent.CreateConnection(form))
        navigation.onOpenNew(form)
      },
      onConfirmDelete = { on(ChatIntent.ConfirmDelete) },
      onRename = { on(ChatIntent.Rename(it)) },
      onPassphrase = { on(ChatIntent.Passphrase(it)) },
      onConfirmDeleteMessages = { on(MessageIntent.ConfirmDelete) },
      onDiscardEdit = { on(MessageIntent.DiscardEdit) },
      onSetMessageTierOverride = { messageId, tier -> on(MessageIntent.SetDrawAs(messageId, tier)) },
    ),
    onRetryLoading = { on(ChatIntent.RetryLoading) },
    onOpenRegexSet = navigation.onOpenRegexSet,
  )
}

@Composable
internal fun ChatContent(
  ui: ChatUi,
  input: ComposerInput,
  place: PanelPlace,
  actions: ChatScreenActions,
  times: ChatTimes,
  modifier: Modifier = Modifier,
  rendering: MessageRendering = MessageRendering(),
  regexSlot: ChatRegexPanelSlot = ChatRegexPanelSlot.None,
) {
  val list = rememberLazyListState()
  val showingSends = remember(actions, list) { actions.beforeEverySend(list::showLatestMessage) }
  val page = ui.state.page
  val on = actions.messages.on
  val selected = ui.work.selection?.let { page?.selectedOf(it) }
  val selecting = selected != null
  val copier = rememberMessageCopier { on(MessageIntent.Copied(it)) }
  LeaveSelectionOnBack(selecting, on)
  MessageLinkHost(onCopyLink = { on(MessageIntent.Copied(CopiedText.Link)) }) {
    BoxWithConstraints(modifier.fillMaxSize().selectionKeys(selecting, on)) {
      val standing = sidePanelStands(GlorianaTheme.widthClass, maxWidth)
      val open = if (standing) place.standingOpen else place.modalOpen
      val panel = actions.panel(standing)
      val modalAvailable = !standing && page != null
      val modal = ModalPanel(
        open = modalAvailable && open,
        swipeable = modalAvailable,
        onOpenChange = { opens -> if (opens) panel.onOpen() else panel.onClose() },
      )
      ClearFocusWhen(modal.open)
      val boundRegexSlot = remember(regexSlot, panel, actions.onOpenRegexSet) {
        regexSlot.withOpenSet { setId ->
          panel.onClose()
          actions.onOpenRegexSet(setId)
        }
      }
      ModalSidePanel(
        modal,
        panel = { if (page != null) ChatSettingsPanel(page, place.subpage, times, panel, boundRegexSlot) },
        modifier = Modifier.fillMaxSize(),
      ) {
        Row(Modifier.fillMaxSize().windowInsetsPadding(LocalScreenInsets.current)) {
          Column(Modifier.weight(1f).fillMaxHeight()) {
            if (selected != null) {
              SelectionBar(selected, on, copy = { copier(it, CopiedText.Selection(it.size)) })
            } else {
              ChatHeader(ui.state, HeaderPanel(standing, standing && open), actions.header)
            }
            HorizontalDivider(thickness = 1.dp, color = GlorianaTheme.colors.borderSubtle)
            ChatBody(ui, input, showingSends, list, rendering, Modifier.weight(1f))
          }
          if (standing && page != null) {
            StandingSidePanel(open) { ChatSettingsPanel(page, place.subpage, times, panel, boundRegexSlot) }
          }
        }
      }
      val ask = ui.ask
      if (ask != null && page != null) ChatAskShown(ask, page, showingSends.asks)
    }
  }
}

@Composable
private fun ChatBody(
  ui: ChatUi,
  input: ComposerInput,
  actions: ChatScreenActions,
  list: LazyListState,
  rendering: MessageRendering,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val column = Modifier.widthIn(max = ColumnMaxWidth).fillMaxWidth()
  val gutter = GlorianaTheme.gutter
  val sendOnEnter = enterSends
  Column(modifier.fillMaxWidth().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
    when (val state = ui.state) {
      is ChatPageState.Loading -> {
        MessageSkeletons(column.weight(1f))
        ChatComposer(
          input,
          ComposerButton.Disabled,
          Impersonate("", ImpersonateState.Blocked),
          ImproveWritingState.Blocked,
          actions.composer,
          sendOnEnter,
          column.padding(horizontal = gutter),
        )
      }
      ChatPageState.CouldNotLoad -> RetryNote(
        stringResource(Res.string.chat_not_loaded),
        Res.string.chat_not_loaded_detail,
        column.padding(gutter, spacing.s16),
        onRetry = actions.onRetryLoading,
      )
      ChatPageState.Gone -> Spacer(Modifier.weight(1f))
      is ChatPageState.Shown -> {
        ChatMessages(state.page, ui.work, actions.messages, list, column.weight(1f), rendering)
        ComposerArea(state.page, ui, input, actions, sendOnEnter, column)
      }
    }
  }
}

@Composable
private fun ComposerArea(
  page: ChatPage,
  ui: ChatUi,
  input: ComposerInput,
  actions: ChatScreenActions,
  sendOnEnter: Boolean,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val (bottomPadding, foot) = when {
    !page.canGoOn -> spacing.s8 to @Composable { CharacterDeletedBox() }
    ui.work.selection == null -> 0.dp to @Composable {
      val button = if (page.generating) ComposerButton.Stop else ComposerButton.Send
      ChatComposer(
        input,
        button,
        page.impersonate(),
        page.improveWriting,
        actions.composer,
        sendOnEnter,
      )
    }
    else -> spacing.s8 to null
  }
  Column(
    modifier.padding(start = GlorianaTheme.gutter, end = GlorianaTheme.gutter, bottom = bottomPadding),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    ChatNotes(page, ui.note, ui.work.recalled, ui.work.improved, actions.notes)
    foot?.invoke()
  }
}

private fun ChatPage.impersonate(): Impersonate {
  val state = when {
    impersonation is LiveImpersonation.Writing -> ImpersonateState.Writing
    generating -> ImpersonateState.Blocked
    else -> ImpersonateState.Ready
  }
  return Impersonate(personaName, state)
}

private val ChatPage.improveWriting: ImproveWritingState
  get() = when {
    improvement is LiveWritingImprovement.Writing -> ImproveWritingState.Writing
    generating -> ImproveWritingState.Blocked
    else -> ImproveWritingState.Ready
  }
