package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import kotlin.uuid.Uuid

internal fun testConnection(
  name: String = "Host",
  id: Uuid = Uuid.random(),
  key: SealedSecret? = null,
) = Connection(
  id = id,
  fields = ConnectionFields(name, ApiFormat.OpenAiChatCompletions, "https://api.example.com/v1", "gpt-4"),
  key = key,
  headers = emptyList(),
)

internal fun testChatPage(
  messages: List<ShownMessage> = emptyList(),
  chatId: Uuid = Uuid.random(),
  characterId: Uuid = Uuid.random(),
  presetId: Uuid = Uuid.random(),
  connectionId: Uuid? = Uuid.random(),
  connection: Connection? = null,
  title: String = "Ada",
  characterName: String = title,
  speaker: ChatSpeaker = ChatSpeaker.Of(characterId, characterName, avatarPath = null),
  writing: Boolean = false,
  logs: KeptLogs = KeptLogs.Known(emptySet()),
  impersonation: LiveImpersonation? = null,
  summary: ChatSummaryUi = ChatSummaryUi.Empty,
  display: ChatDisplayState = ChatDisplayState(),
) = ChatPage(
  chat = Chat(
    chatId,
    title,
    if (speaker is ChatSpeaker.Deleted) emptyList() else listOf(characterId),
    Uuid.random(),
    presetId,
    connectionId,
  ),
  speaker = speaker,
  connection = connection,
  messages = messages,
  choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
  writing = writing,
  processHold = ProcessHold.Released,
  logs = logs,
  impersonation = impersonation,
  lorebooks = ChatLorebooks.None,
  summary = summary,
  display = display,
)

internal fun testChatScreenActions(
  header: HeaderActions = testHeaderActions(),
  messages: BubbleActions = testBubbleActions(),
  composer: ComposerActions = testComposerActions(),
  notes: NoteActions = testNoteActions(),
  panel: (standing: Boolean) -> PanelActions = { testPanelActions() },
  asks: AskActions = testAskActions(),
  onRetryLoading: () -> Unit = {},
) = ChatScreenActions(
  header = header,
  messages = messages,
  composer = composer,
  notes = notes,
  panel = panel,
  asks = asks,
  onRetryLoading = onRetryLoading,
)

internal fun testHeaderActions(
  onBack: () -> Unit = {},
  onTogglePanel: (standing: Boolean, opens: Boolean) -> Unit = { _, _ -> },
) = HeaderActions(
  onBack = onBack,
  onTogglePanel = onTogglePanel,
)

internal fun testBubbleActions(
  onRetry: () -> Unit = {},
  onOpenConnection: (Uuid) -> Unit = {},
  on: (MessageIntent) -> Unit = {},
  onOpenLog: (Uuid) -> Unit = {},
  onOpenSummary: () -> Unit = {},
  onRunChatScripts: (onComplete: (Boolean) -> Unit) -> Unit = {},
  onSetBlockOpen: (BlockKind, Boolean) -> Unit = { _, _ -> },
) = BubbleActions(
  onRetry = onRetry,
  onOpenConnection = onOpenConnection,
  on = on,
  onOpenLog = onOpenLog,
  onOpenSummary = onOpenSummary,
  onRunChatScripts = onRunChatScripts,
  onSetBlockOpen = { onSetBlockOpen(it.kind, it.open) },
)

internal fun testComposerActions(
  onSend: () -> Unit = {},
  onStop: () -> Unit = {},
  onAddShortcuts: () -> Unit = {},
  onImpersonate: () -> Unit = {},
  beforeInsert: (() -> Unit) -> Unit = { it() },
  onImproveWriting: () -> Unit = {},
) = ComposerActions(
  onSend = onSend,
  onStop = onStop,
  onAddShortcuts = onAddShortcuts,
  onImpersonate = onImpersonate,
  beforeInsert = beforeInsert,
  onImproveWriting = onImproveWriting,
)

internal fun testNoteActions(
  onDismiss: () -> Unit = {},
  onOpenConnection: (Uuid) -> Unit = {},
  onOpenLog: (Uuid) -> Unit = {},
  onExportAgain: () -> Unit = {},
  onRetryDelete: () -> Unit = {},
  onMessage: (MessageIntent) -> Unit = {},
  summary: SummaryNoteActions = testSummaryNoteActions(),
  onOpenWritingSettings: () -> Unit = {},
) = NoteActions(
  onDismiss = onDismiss,
  onOpenConnection = onOpenConnection,
  onOpenLog = onOpenLog,
  onExportAgain = onExportAgain,
  onRetryDelete = onRetryDelete,
  onMessage = onMessage,
  summary = summary,
  onOpenWritingSettings = onOpenWritingSettings,
)

internal fun testSummaryNoteActions(
  onTryNow: () -> Unit = {},
  onOpenSummarySettings: () -> Unit = {},
  onOpenLog: (Uuid) -> Unit = {},
  onOpenPreset: (Uuid) -> Unit = {},
  onDismissFailure: () -> Unit = {},
  onDismissPresetWarning: () -> Unit = {},
) = SummaryNoteActions(
  onTryNow = onTryNow,
  onOpenSummarySettings = onOpenSummarySettings,
  onOpenLog = onOpenLog,
  onOpenPreset = onOpenPreset,
  onDismissFailure = onDismissFailure,
  onDismissPresetWarning = onDismissPresetWarning,
)

internal fun testPanelActions(
  onOpen: () -> Unit = {},
  onClose: () -> Unit = {},
  onShow: (PanelSubpage?) -> Unit = {},
  onPick: (PickerKind, Uuid) -> Unit = { _, _ -> },
  onAttachLorebook: (Uuid) -> Unit = {},
  onDetachLorebook: (Uuid) -> Unit = {},
  onRename: () -> Unit = {},
  onOpenContextLogs: () -> Unit = {},
  onExport: () -> Unit = {},
  onDelete: () -> Unit = {},
  onOpenCharacter: (Uuid) -> Unit = {},
  onOpenSummary: () -> Unit = {},
  onSetChatTierOverride: (RenderingTier?) -> Unit = {},
  onSetChatScriptsAllowed: (Boolean) -> Unit = {},
  onOpenItem: (PickerKind, Uuid) -> Unit = { _, _ -> },
  onOpenLorebook: (Uuid) -> Unit = {},
) = PanelActions(
  onOpen = onOpen,
  onClose = onClose,
  onShow = onShow,
  onPick = onPick,
  onAttachLorebook = onAttachLorebook,
  onDetachLorebook = onDetachLorebook,
  onRename = onRename,
  onOpenContextLogs = onOpenContextLogs,
  onExport = onExport,
  onDelete = onDelete,
  onOpenCharacter = onOpenCharacter,
  onOpenSummary = onOpenSummary,
  onSetChatTierOverride = onSetChatTierOverride,
  onSetChatScriptsAllowed = onSetChatScriptsAllowed,
  onOpenItem = onOpenItem,
  onOpenLorebook = onOpenLorebook,
)

internal fun testAskActions(
  onDismiss: () -> Unit = {},
  onSendWith: (Uuid) -> Unit = {},
  onCreateConnection: () -> Unit = {},
  onConfirmDelete: () -> Unit = {},
  onRename: (String) -> Unit = {},
  onPassphrase: (PassphraseIntent) -> Unit = {},
  onConfirmDeleteMessages: () -> Unit = {},
  onDiscardEdit: () -> Unit = {},
  onSetMessageTierOverride: (Uuid, RenderingTier?) -> Unit = { _, _ -> },
) = AskActions(
  onDismiss = onDismiss,
  onSendWith = onSendWith,
  onCreateConnection = onCreateConnection,
  onConfirmDelete = onConfirmDelete,
  onRename = onRename,
  onPassphrase = onPassphrase,
  onConfirmDeleteMessages = onConfirmDeleteMessages,
  onDiscardEdit = onDiscardEdit,
  onSetMessageTierOverride = onSetMessageTierOverride,
)
