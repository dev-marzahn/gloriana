package dev.marzahn.gloriana.logic.template.engine

import kotlin.time.Duration

fun interface ScriptEngine {
  fun open(limits: ScriptLimits): ScriptSession
}

interface ScriptSession : AutoCloseable {
  val timeLeft: Duration

  suspend fun evaluate(source: String): ScriptResult<String>

  suspend fun regex(pattern: String, flags: String, text: String, limit: Duration): ScriptResult<RegexMatch?>
}

data class ScriptLimits(val perCall: Duration, val perTask: Duration, val memoryBytes: Long)

sealed interface ScriptResult<out T> {
  data class Value<out T>(val value: T) : ScriptResult<T>

  sealed interface Stopped : ScriptResult<Nothing>

  data class Failed(val message: String) : Stopped

  data object OutOfTime : Stopped

  data object OutOfMemory : Stopped
}

data class RegexMatch(val index: Int, val groups: List<String?>)
