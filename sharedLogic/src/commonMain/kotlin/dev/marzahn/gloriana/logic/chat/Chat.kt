package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.storage.createdAt
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class Chat(
  val id: Uuid,
  val title: String,
  val characterIds: List<Uuid>,
  val personaId: Uuid,
  val presetId: Uuid,
  val connectionId: Uuid?,
) {
  val startedAt: Instant get() = createdAt(id)
}

data class LatestMessage(val state: SwipeState, val at: Instant)

data class LatestText(val role: MessageRole, val text: String, val position: Long)

data class ChatSummary(
  val id: Uuid,
  val title: String,
  val characterId: Uuid?,
  val connectionId: Uuid?,
  val latest: LatestMessage?,
  val latestText: LatestText?,
) {
  val activeAt: Instant get() = latest?.at ?: createdAt(id)
}

sealed interface ChatSettingChange {
  data class Persona(val id: Uuid) : ChatSettingChange

  data class Preset(val id: Uuid) : ChatSettingChange

  data class Connection(val id: Uuid) : ChatSettingChange
}

enum class ChatChangeResult { Changed, ChatGone, PickedGone, Failed }

enum class ChatRenameResult { Renamed, ChatGone, StorageFull, Failed }

enum class MessageRole { User, Character }

enum class SwipeState { Complete, Unfinished, Failed }

sealed interface SwipeEnd {
  val state: SwipeState

  data object Complete : SwipeEnd {
    override val state = SwipeState.Complete
  }

  data object Unfinished : SwipeEnd {
    override val state = SwipeState.Unfinished
  }

  data class Failed(val logId: Uuid?) : SwipeEnd {
    override val state = SwipeState.Failed
  }
}

data class Swipe(
  val id: Uuid,
  val index: Int,
  val text: String,
  val reasoning: String,
  val end: SwipeEnd,
) {
  val state: SwipeState get() = end.state
}

data class FailedNewSwipe(val swipeId: Uuid, val logId: Uuid?)

data class ChatMessage(
  val id: Uuid,
  val position: Long,
  val role: MessageRole,
  val speakingCharacterId: Uuid?,
  val hidden: Boolean,
  val shown: Swipe,
  val swipeCount: Int,
  val failedNewSwipe: FailedNewSwipe?,
) {
  val isGreeting: Boolean get() = role == MessageRole.Character && position == GREETING_POSITION
}

internal const val GREETING_POSITION = 0L

data class ReplyText(val text: String, val reasoning: String) {
  val isEmpty: Boolean get() = text.isEmpty() && reasoning.isEmpty()

  operator fun plus(delta: ReplyText) = ReplyText(text + delta.text, reasoning + delta.reasoning)

  companion object {
    val Empty = ReplyText("", "")
  }
}

internal sealed interface DraftKind {
  val replyKind: ReplyKind

  val ask: PromptAsk

  sealed interface NewSwipe : DraftKind {
    fun shows(state: SwipeState): Boolean
  }

  data object Reply : NewSwipe {
    override val replyKind = ReplyKind.Reply

    override val ask = PromptAsk.NextReply

    override fun shows(state: SwipeState) = true
  }

  data object Swipe : NewSwipe {
    override val replyKind = ReplyKind.Swipe

    override val ask = PromptAsk.NewSwipe

    override fun shows(state: SwipeState) = state != SwipeState.Failed
  }

  data class Continuation(val swipeIndex: Int, val postfix: ContinuePostfix) : DraftKind {
    override val replyKind = ReplyKind.Continue

    override val ask = PromptAsk.Continuation
  }
}

internal class ReplyDraft(val id: Uuid, val messageId: Uuid, val kind: DraftKind, val startsFrom: ReplyText) {
  fun withJoint(arrived: ReplyText): ReplyText = when (kind) {
    is DraftKind.Continuation -> arrived.copy(text = kind.postfix.leading(startsFrom.text, arrived.text))
    is DraftKind.NewSwipe -> arrived
  }
}

data class NewChatDefaults(val personaId: Uuid?, val presetId: Uuid?, val connectionId: Uuid?)

sealed interface Greeting {
  data object First : Greeting

  data class Alternate(val index: Int) : Greeting
}

data class NewChat(
  val characterId: Uuid,
  val personaId: Uuid,
  val presetId: Uuid,
  val connectionId: Uuid?,
  val greeting: Greeting = Greeting.First,
)

enum class ChatDeleteResult { Deleted, Gone, Failed }

sealed interface StartChatResult {
  data class Started(val chatId: Uuid) : StartChatResult

  data object CharacterGone : StartChatResult

  data object CharacterUnreadable : StartChatResult

  data object GreetingGone : StartChatResult

  data object PersonaGone : StartChatResult

  data object PresetGone : StartChatResult

  data object ConnectionGone : StartChatResult

  data object StorageFull : StartChatResult

  data object Failed : StartChatResult
}

internal data class ImportedSwipe(val text: String, val reasoning: String)

internal data class ImportedMessage(
  val role: MessageRole,
  val speakingCharacterId: Uuid?,
  val hidden: Boolean,
  val swipes: List<ImportedSwipe>,
  val shownSwipe: Int,
) {
  init {
    require(swipes.isNotEmpty() && shownSwipe in swipes.indices) {
      "Invalid shownSwipe $shownSwipe for ${swipes.size} swipes"
    }
  }
}

internal data class ImportedChat(
  val title: String,
  val characterIds: List<Uuid>,
  val personaId: Uuid,
  val presetId: Uuid,
  val messages: List<ImportedMessage>,
  val lorebookIds: List<Uuid> = emptyList(),
  val regexSetIds: List<Uuid> = emptyList(),
)

internal sealed interface ImportChatResult {
  data class Imported(val chatId: Uuid) : ImportChatResult

  data object StorageFull : ImportChatResult

  data object Failed : ImportChatResult
}
