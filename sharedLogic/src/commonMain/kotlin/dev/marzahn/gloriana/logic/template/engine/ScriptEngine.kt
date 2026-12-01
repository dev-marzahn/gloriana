package dev.marzahn.gloriana.logic.template.engine

import kotlin.time.Duration

fun interface ScriptEngine {
  fun open(limits: ScriptLimits): ScriptSession
}

interface ScriptSession : AutoCloseable {
  suspend fun evaluate(source: String): ScriptResult<String>

  suspend fun regex(pattern: String, flags: String, text: String, limit: Duration): ScriptResult<RegexMatch?>
}

data class ScriptLimits(val perCall: Duration, val perTask: Duration, val memoryBytes: Long)

sealed interface ScriptResult<out T> {
  data class Value<out T>(val value: T) : ScriptResult<T>

  data class Failed(val message: String) : ScriptResult<Nothing>

  data object OutOfTime : ScriptResult<Nothing>

  data object OutOfMemory : ScriptResult<Nothing>
}

data class RegexMatch(val index: Int, val groups: List<String?>)
