package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.lorebook.activation.KeyFailure
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

enum class RequestKind(val usesLibrary: Boolean = true) {
  Reply,
  Swipe,
  Continue,
  Impersonate,
  Summarisation,
  ImproveWriting(usesLibrary = false),
}

enum class RequestFailure {
  Unreachable,
  Timeout,
  KeyRejected,
  RateLimited,
  HostError,
  NotSent,
  KeysNotReady,
  Refused,
  SummaryTooLong,
  WritingTooLong,
  EndedEarly,
  GlorianaProblem,
}

data class ContextLogSummary(
  val id: Uuid,
  val chatId: Uuid,
  val sentAt: Instant,
  val kind: RequestKind,
  val failure: RequestFailure?,
  val model: String,
  val total: TokenCount,
  val latestMessage: String?,
  val latestMessageBy: MessageRole?,
  val writesAs: String?,
)

@Serializable
data class UsedLibrary(val preset: String?, val lorebooks: List<String>, val regexScripts: List<String>)

enum class CharacterPart { Description, Personality, Scenario, ExampleMessages, CharacterNote }

sealed interface LogOrigin {
  sealed interface Placed : LogOrigin

  sealed interface FromChat : LogOrigin

  data class PresetEntry(val name: String) : Placed

  data object NewChat : Placed

  data object OpeningTurn : Placed

  data class Character(val part: CharacterPart) : Placed

  data class Persona(val name: String) : Placed

  data class Wrapper(val prompt: WrapperPrompt) : Placed

  data class Lorebook(val name: String) : Placed

  data class MarkedLore(val marker: String, val entry: String) : Placed

  data object SummaryPrompt : Placed

  data object SummarySources : Placed

  data object WritingPrompt : Placed

  data object WritingDraft : Placed

  data object Message : FromChat

  data object Greeting : FromChat
}

data class LoggedSection(
  val origin: LogOrigin,
  val role: PromptRole,
  val text: String,
  val count: TokenCount,
  val ejsErrors: List<EjsError>,
)

@Serializable
data class FiredLorebookEntry(val name: String, val lorebook: String, val keys: List<String>)

@Serializable
data class FailedLorebookKey(val name: String, val lorebook: String, val key: String, val failure: KeyFailure)

@Serializable
data class FailedRegexScript(val scriptName: String, val message: String)

@Serializable
enum class RewriteTarget { UserMessage, Reply, Reasoning }

@Serializable
data class RewrittenByRegex(val target: RewriteTarget, val scriptName: String)

data class ContextLog(
  val summary: ContextLogSummary,
  val host: String,
  val budget: Int,
  val characterName: String,
  val used: UsedLibrary,
  val sections: List<LoggedSection>,
  val dropped: List<LoggedSection>,
  val firedEntries: List<FiredLorebookEntry>,
  val seed: Long? = null,
  val failedLoreKeys: List<FailedLorebookKey> = emptyList(),
  val failedRegexScripts: List<FailedRegexScript> = emptyList(),
  val rewrittenByRegexScripts: List<RewrittenByRegex> = emptyList(),
)
