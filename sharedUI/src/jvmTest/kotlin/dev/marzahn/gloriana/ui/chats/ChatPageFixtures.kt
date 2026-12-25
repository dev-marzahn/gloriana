package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.tasks.ProcessHold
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

internal fun testChat(
  title: String = "Ada",
  characterIds: List<Uuid> = listOf(Uuid.random()),
  presetId: Uuid = Uuid.random(),
  connectionId: Uuid? = Uuid.random(),
  id: Uuid = Uuid.random(),
) = Chat(id, title, characterIds, personaId = Uuid.random(), presetId, connectionId)

internal fun testChatPage(
  messages: List<ShownMessage> = emptyList(),
  chat: Chat = testChat(),
  characterName: String = chat.title,
  writing: Boolean = false,
  logs: KeptLogs = KeptLogs.Known(emptySet()),
) = ChatPage(
  chat = chat,
  speaker = chat.characterIds.singleOrNull()
    ?.let { ChatSpeaker.Of(it, characterName, avatarPath = null) }
    ?: ChatSpeaker.Deleted,
  connection = null,
  messages = messages,
  choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
  writing = writing,
  processHold = ProcessHold.Released,
  logs = logs,
  impersonation = null,
  lorebooks = ChatLorebooks.None,
  summary = ChatSummaryUi.Empty,
)

internal fun testHeaderActions(
  onBack: () -> Unit = {},
  onTogglePanel: (standing: Boolean, opens: Boolean) -> Unit = { _, _ -> },
) = HeaderActions(
  onBack = onBack,
  onTogglePanel = onTogglePanel,
)

internal val testBubbleActions = BubbleActions(
  onRetry = {},
  onOpenConnection = {},
  on = {},
  onOpenLog = {},
  onOpenSummary = {},
  onRunChatScripts = {},
  onSetBlockOpen = {},
)

internal val testComposerActions = ComposerActions(
  onSend = {},
  onStop = {},
  onAddShortcuts = {},
  onImpersonate = {},
  beforeInsert = { it() },
  onImproveWriting = {},
)

internal val testSummaryNoteActions = SummaryNoteActions(
  onTryNow = {},
  onOpenSummarySettings = {},
  onOpenLog = {},
  onOpenPreset = {},
  onDismissFailure = {},
  onDismissPresetWarning = {},
)

internal val testNoteActions = NoteActions(
  onDismiss = {},
  onOpenConnection = {},
  onOpenLog = {},
  onExportAgain = {},
  onRetryDelete = {},
  onMessage = {},
  summary = testSummaryNoteActions,
  onOpenWritingSettings = {},
)

internal val testPanelActions = PanelActions(
  onOpen = {},
  onClose = {},
  onShow = {},
  onPick = { _, _ -> },
  onAttachLorebook = {},
  onDetachLorebook = {},
  onRename = {},
  onOpenContextLogs = {},
  onExport = {},
  onDelete = {},
  onOpenCharacter = {},
  onOpenSummary = {},
  onSetChatTierOverride = {},
  onSetChatScriptsAllowed = {},
  onOpenItem = { _, _ -> },
  onOpenLorebook = {},
)

private val testAskActions = AskActions(
  onDismiss = {},
  onSendWith = {},
  onCreateConnection = {},
  onConfirmDelete = {},
  onRename = {},
  onPassphrase = {},
  onConfirmDeleteMessages = {},
  onDiscardEdit = {},
  onSetMessageTierOverride = { _, _ -> },
)

internal val testChatScreenActions = ChatScreenActions(
  header = testHeaderActions(),
  messages = testBubbleActions,
  composer = testComposerActions,
  notes = testNoteActions,
  panel = { testPanelActions },
  asks = testAskActions,
  onRetryLoading = {},
)
