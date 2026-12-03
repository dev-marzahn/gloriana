package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.Connection
import kotlinx.coroutines.flow.Flow

enum class SectionRole {
  System,
  User,
  Assistant,
}

enum class ExampleSide { User, Character }

data class ExampleSpeaker(val side: ExampleSide, val name: String)

sealed interface PromptSection {
  val role: SectionRole
  val text: String
  val spoken: String
}

class TextSection(override val role: SectionRole, override val text: String) : PromptSection {
  override val spoken get() = text
}

class ExampleTurnSection(val speaker: ExampleSpeaker, override val text: String) : PromptSection {
  override val role = SectionRole.System

  override val spoken: String
    get() = "${speaker.name}: ".let { label -> if (text.startsWith(label)) text else label + text }
}

enum class FinishReason {
  Completed,
  MaxTokens,
  Refused,
  Unfinished,
}

sealed interface ModelEvent {
  data class TextDelta(val text: String) : ModelEvent

  data class ReasoningDelta(val text: String) : ModelEvent

  data class Usage(val promptTokens: Long?, val replyTokens: Long?) : ModelEvent

  data class Finish(val reason: FinishReason) : ModelEvent

  data class Failed(val error: ModelApiError) : ModelEvent
}

fun interface ModelApi {
  fun reply(sections: List<PromptSection>, connection: Connection): Flow<ModelEvent>
}
