package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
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

internal fun noOpChatScreenActions() = ChatScreenActions(
  header = HeaderActions({}, { _, _ -> }),
  messages = BubbleActions({}, {}, {}, {}, {}, {}, { _, _ -> }),
  composer = ComposerActions({}, {}, {}, {}, { it() }),
  notes = NoteActions({}, {}, {}, {}, {}, SummaryNoteActions({}, {}, {}, {}, {}, {})),
  panel = { PanelActions({}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) },
  asks = AskActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
  onRetryLoading = {},
)
