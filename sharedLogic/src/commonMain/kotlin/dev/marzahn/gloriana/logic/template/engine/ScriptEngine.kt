package dev.marzahn.gloriana.logic.template.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

fun interface ScriptEngine {
  fun open(limits: ScriptLimits): ScriptSession
}

interface ScriptSession : AutoCloseable {
  val timeLeft: Duration

  suspend fun evaluate(source: String): ScriptResult<String>

  suspend fun regex(pattern: String, flags: String, text: String, limit: Duration): ScriptResult<RegexOutcome>

  suspend fun regexMatches(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexMatchesOutcome>
}

data class ScriptLimits(val perCall: Duration, val perTask: Duration, val memoryBytes: Long)

sealed interface ScriptResult<out T> {
  data class Value<out T>(val value: T) : ScriptResult<T>

  sealed interface Stopped : ScriptResult<Nothing>

  data class Failed(val message: String) : Stopped

  data object OutOfTime : Stopped

  data object OutOfMemory : Stopped
}

@Serializable
sealed interface RegexOutcome {
  @Serializable
  @SerialName("match")
  data class Match(val index: Int, val groups: List<String?>) : RegexOutcome

  @Serializable
  @SerialName("none")
  data object NoMatch : RegexOutcome

  @Serializable
  @SerialName("invalid")
  data class InvalidPattern(val message: String) : RegexOutcome
}

@Serializable
data class RegexMatch(
  val index: Int,
  val groups: List<String?>,
  val namedGroups: Map<String, String?> = emptyMap(),
)

@Serializable
sealed interface RegexMatchesOutcome {
  @Serializable
  @SerialName("matches")
  data class Matches(val matches: List<RegexMatch>) : RegexMatchesOutcome

  @Serializable
  @SerialName("invalid")
  data class InvalidPattern(val message: String) : RegexMatchesOutcome
}
