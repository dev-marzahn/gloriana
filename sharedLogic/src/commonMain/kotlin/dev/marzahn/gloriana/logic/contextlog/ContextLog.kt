package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

enum class RequestKind { Reply }

enum class RequestFailure {
  Unreachable,
  Timeout,
  KeyRejected,
  RateLimited,
  HostError,
  NotSent,
  KeysNotReady,
  Refused,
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
  val latestMessage: String,
)

@Serializable
data class UsedLibrary(val preset: String, val lorebooks: List<String>, val regexScripts: List<String>)

data class LoggedSection(val origin: SectionOrigin, val role: SectionRole, val text: String, val count: TokenCount)

@Serializable
data class FiredLorebookEntry(val name: String, val lorebook: String, val keys: List<String>)

data class ContextLog(
  val summary: ContextLogSummary,
  val host: String,
  val budget: Int,
  val used: UsedLibrary,
  val entryNames: Map<String, String>,
  val sections: List<LoggedSection>,
  val dropped: List<LoggedSection>,
  val firedEntries: List<FiredLorebookEntry>,
)
