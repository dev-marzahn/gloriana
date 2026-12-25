package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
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

internal val testChatPageActions = ChatPageActions(on = {}, open = {})

internal fun testBubbleContext(
  page: ChatPage,
  maxWidth: Dp = 360.dp,
  chat: ChatPageActions = testChatPageActions,
  rendering: MessageRendering = MessageRendering(),
): BubbleContext {
  val blockStates = BlockStates(page.display.blockStates) { kind, open -> chat.on(ChatIntent.SetBlockOpen(kind, open)) }
  return BubbleContext(
    page = page,
    work = MessageWorkUi.Idle,
    maxWidth = maxWidth,
    actions = BubbleActions(chat, copy = {}, onTextLaidOut = {}),
    rendering = rendering,
    blocks = ShownBlockStates(visible = blockStates, staged = blockStates, generation = null),
  )
}

internal val testComposerActions = ComposerActions(
  onSend = {},
  onStop = {},
  onAddShortcuts = {},
  onImpersonate = {},
  beforeInsert = { it() },
  onImproveWriting = {},
)

internal val testPanelActions = PanelActions(
  onOpen = {},
  onClose = {},
  onShow = {},
  chat = testChatPageActions,
)

internal val testChatScreenActions = ChatScreenActions(
  chat = testChatPageActions,
  header = testHeaderActions(),
  composer = testComposerActions,
  panel = { testPanelActions },
)
