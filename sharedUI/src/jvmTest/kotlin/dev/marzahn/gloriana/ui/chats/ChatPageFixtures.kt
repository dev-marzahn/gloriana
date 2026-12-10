package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import kotlin.uuid.Uuid

internal fun testChatPage(
  messages: List<ShownMessage> = emptyList(),
  characterId: Uuid = Uuid.random(),
  connectionId: Uuid? = Uuid.random(),
  speaker: ChatSpeaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
  writing: Boolean = false,
  title: String = "Ada",
  logs: KeptLogs = KeptLogs.Known(emptySet()),
) = ChatPage(
  chat = Chat(Uuid.random(), title, listOf(characterId), Uuid.random(), Uuid.random(), connectionId),
  speaker = speaker,
  connection = null,
  messages = messages,
  choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
  writing = writing,
  backgroundRefused = false,
  logs = logs,
  impersonation = null,
  lorebooks = ChatLorebooks.None,
  summary = ChatSummaryUi.Empty,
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

internal fun noOpChatScreenActions() = ChatScreenActions(
  header = HeaderActions({}, { _, _ -> }),
  messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
  composer = ComposerActions({}, {}, {}, {}, { it() }),
  notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
  panel = { testPanelActions() },
  asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
  onRetryLoading = {},
)
