package dev.marzahn.gloriana.logic.chat

import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val UUID_V7_RANDOM_BITS_IN_HIGH_HALF = 16

data class Chat(
  val id: Uuid,
  val title: String,
  val characterIds: List<Uuid>,
  val personaId: Uuid,
  val presetId: Uuid,
  val connectionId: Uuid?,
) {
  val startedAt: Instant get() = startTimeOf(id)
}

internal fun startTimeOf(chatId: Uuid): Instant =
  chatId.toLongs { high, _ -> Instant.fromEpochMilliseconds(high ushr UUID_V7_RANDOM_BITS_IN_HIGH_HALF) }

data class LatestMessage(val role: MessageRole, val text: String, val state: SwipeState, val at: Instant)

data class ChatSummary(
  val id: Uuid,
  val title: String,
  val characterId: Uuid?,
  val connectionId: Uuid?,
  val latest: LatestMessage?,
) {
  val activeAt: Instant get() = latest?.at ?: startTimeOf(id)
}

sealed interface ChatSettingChange {
  data class Persona(val id: Uuid) : ChatSettingChange

  data class Preset(val id: Uuid) : ChatSettingChange

  data class Connection(val id: Uuid) : ChatSettingChange
}

enum class ChatChangeResult { Changed, ChatGone, PickedGone, Failed }

enum class MessageRole { User, Character }

enum class SwipeState { Complete, Unfinished, Failed }

data class Swipe(val index: Int, val text: String, val reasoning: String, val state: SwipeState)

data class ChatMessage(
  val id: Uuid,
  val position: Long,
  val role: MessageRole,
  val speakingCharacterId: Uuid?,
  val hidden: Boolean,
  val shown: Swipe,
)

data class ReplyText(val text: String, val reasoning: String) {
  val isEmpty: Boolean get() = text.isEmpty() && reasoning.isEmpty()

  operator fun plus(delta: ReplyText) = ReplyText(text + delta.text, reasoning + delta.reasoning)

  companion object {
    val Empty = ReplyText("", "")
  }
}

internal class ReplyDraft(val id: Uuid, val messageId: Uuid)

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

  data object GreetingGone : StartChatResult

  data object PersonaGone : StartChatResult

  data object PresetGone : StartChatResult

  data object ConnectionGone : StartChatResult

  data object StorageFull : StartChatResult

  data object Failed : StartChatResult
}
