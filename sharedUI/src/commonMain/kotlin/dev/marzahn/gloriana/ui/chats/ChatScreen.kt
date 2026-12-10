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
import dev.marzahn.gloriana.ui.characters.openCharacterFromChat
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
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_not_loaded
import dev.marzahn.gloriana.ui.resources.chat_not_loaded_detail
import dev.marzahn.gloriana.ui.resources.discard_edit_quitting_name
import dev.marzahn.gloriana.ui.resources.discard_edit_text
import dev.marzahn.gloriana.ui.resources.discard_edit_title
import dev.marzahn.gloriana.ui.settings.shortcuts.openShortcutButtons
import dev.marzahn.gloriana.ui.settings.summary.openSummarySettings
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
) {
  fun beforeEverySend(first: () -> Unit) = ChatScreenActions(
    header,
    messages,
    composer.beforeSend(first),
    notes,
    panel,
    asks.beforeSendWith(first),
    onRetryLoading,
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
  val id: Uuid,
  val navigator: ShellNavigator,
  val ids: IdFactory,
  val onExport: () -> Unit,
  val leaving: (() -> Unit) -> Unit,
) {
  fun leaveTo(go: ShellNavigator.() -> Unit) = leaving { navigator.go() }

  fun newConnectionForm() =
    ConnectionRoute.New(NewConnectionStart.FromNothing, Opening.fresh(ids), AfterSave.UseInChat(id))

  fun openChatItem(kind: PickerKind, itemId: Uuid): ShellNavigator.() -> Unit = {
    when (kind) {
      PickerKind.Persona -> openPersonaFromChat(itemId)
      PickerKind.Connection -> openConnectionFromChat(itemId)
      PickerKind.Preset -> openPresetFromChat(itemId)
    }
  }
}

@Composable
fun ChatScreen(route: ChatRoute, modifier: Modifier = Modifier, viewModel: ChatViewModel = koinViewModel()) {
  val id = route.chatId
  val navigator = LocalShellNavigator.current
  val exports: ChatExports = koinInject()
  val ids: IdFactory = koinInject()
  val drafts: ChatDrafts = koinInject()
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
  val navigation = ChatNavigation(
    id,
    navigator,
    ids,
    onExport = { saver.choose(proposedFileName(title, SavedFileType.Jsonl), SavedFileType.Jsonl) },
    leaving = viewModel::leaveEditThen,
  )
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
): PanelActions {
  fun leave(keepPanel: Boolean, go: ShellNavigator.() -> Unit) {
    if (!keepPanel) panel.close(standing)
    navigation.leaveTo(go)
  }
  return PanelActions(
    onOpen = { panel.open(standing) },
    onClose = { panel.close(standing) },
    onShow = { subpage -> navigation.leaving { panel.subpage = subpage } },
    onPick = { kind, id -> on(ChatIntent.Change(kind, id)) },
    onOpenItem = { kind, itemId -> leave(keepPanel = true, navigation.openChatItem(kind, itemId)) },
    onAttachLorebook = { id -> on(ChatIntent.ChangeLorebook(id, LorebookChange.Attach)) },
    onDetachLorebook = { id -> on(ChatIntent.ChangeLorebook(id, LorebookChange.Detach)) },
    onOpenLorebook = { lorebookId -> leave(keepPanel = true) { openLorebookFromChat(lorebookId) } },
    onRename = { on(ChatIntent.AskToRename) },
    onOpenSummary = { leave(keepPanel = false) { openSummary(navigation.id) } },
    onOpenContextLogs = { leave(keepPanel = false) { openContextLogs(navigation.id) } },
    onExport = navigation.onExport,
    onDelete = { on(ChatIntent.AskToDelete) },
    onOpenCharacter = { characterId -> leave(keepPanel = false) { openCharacterFromChat(characterId) } },
  )
}

private fun chatActions(on: (ChatIntent) -> Unit, panel: PanelControl, navigation: ChatNavigation): ChatScreenActions {
  val openConnection: (Uuid) -> Unit = { connectionId -> navigation.leaveTo { openConnectionFromChat(connectionId) } }
  val openLog: (Uuid) -> Unit = { logId ->
    navigation.leaveTo { openContextLog(ContextLogRoute(navigation.id, logId, LogOpenedFrom.Chat)) }
  }
  return ChatScreenActions(
    header = HeaderActions(
      onBack = { navigation.navigator.pop(Destination.Chats) },
      onTogglePanel = { standing, opens -> if (opens) panel.open(standing) else panel.close(standing) },
    ),
    messages = BubbleActions(
      { on(ChatIntent.Retry) },
      openConnection,
      on,
      openLog,
      { navigation.leaveTo { openSummary(navigation.id) } },
    ),
    composer = ComposerActions(
      onSend = { on(ChatIntent.Send) },
      onStop = { on(ChatIntent.Stop) },
      onAddShortcuts = { navigation.leaveTo { openShortcutButtons() } },
      onImpersonate = { on(MessageIntent.Impersonate) },
      beforeInsert = navigation.leaving,
    ),
    notes = NoteActions(
      onDismiss = { on(ChatIntent.DismissNote) },
      onOpenConnection = openConnection,
      onExportAgain = navigation.onExport,
      onRetryDelete = { on(ChatIntent.RetryDelete) },
      onMessage = on,
      summary = SummaryNoteActions(
        onTryNow = { on(ChatIntent.TrySummaryNow) },
        onOpenSummarySettings = { navigation.leaveTo { openSummarySettings() } },
        onOpenLog = openLog,
        onOpenPreset = { presetId -> navigation.leaveTo { openPreset(presetId) } },
        onDismissFailure = { on(ChatIntent.DismissSummaryFailure) },
        onDismissPresetWarning = { on(ChatIntent.DismissPresetSummaryWarning) },
      ),
    ),
    panel = { standing -> panelActions(on, panel, navigation, standing) },
    asks = AskActions(
      onDismiss = { on(ChatIntent.DismissAsk) },
      onSendWith = { on(ChatIntent.SendWith(it)) },
      onCreateConnection = {
        val form = navigation.newConnectionForm()
        on(ChatIntent.CreateConnection(form))
        navigation.leaveTo { openConnection(form) }
      },
      onConfirmDelete = { on(ChatIntent.ConfirmDelete) },
      onRename = { on(ChatIntent.Rename(it)) },
      onPassphrase = { on(ChatIntent.Passphrase(it)) },
      onConfirmDeleteMessages = { on(MessageIntent.ConfirmDelete) },
      onDiscardEdit = { on(MessageIntent.DiscardEdit) },
    ),
    onRetryLoading = { on(ChatIntent.RetryLoading) },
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
) {
  val list = rememberLazyListState()
  val showingSends = remember(actions, list) { actions.beforeEverySend(list::showLatestMessage) }
  val page = ui.state.page
  val on = actions.messages.on
  val selected = ui.work.selection?.let { page?.selectedOf(it) }
  val selecting = selected != null
  val copier = rememberMessageCopier { on(MessageIntent.Copied(it)) }
  LeaveSelectionOnBack(selecting, on)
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
    ModalSidePanel(
      modal,
      panel = { if (page != null) ChatSettingsPanel(page, place.subpage, times, panel) },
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
          ChatBody(ui, input, showingSends, list, Modifier.weight(1f))
        }
        if (standing && page != null) {
          StandingSidePanel(open) { ChatSettingsPanel(page, place.subpage, times, panel) }
        }
      }
    }
    val ask = ui.ask
    if (ask != null && page != null) ChatAskShown(ask, page, showingSends.asks)
  }
}

@Composable
private fun ChatBody(
  ui: ChatUi,
  input: ComposerInput,
  actions: ChatScreenActions,
  list: LazyListState,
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
        ChatMessages(state.page, ui.work, actions.messages, list, column.weight(1f))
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
      ChatComposer(input, button, page.impersonate(), actions.composer, sendOnEnter)
    }
    else -> spacing.s8 to null
  }
  Column(
    modifier.padding(start = GlorianaTheme.gutter, end = GlorianaTheme.gutter, bottom = bottomPadding),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    ChatNotes(page, ui.note, ui.work.recalled, actions.notes)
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
