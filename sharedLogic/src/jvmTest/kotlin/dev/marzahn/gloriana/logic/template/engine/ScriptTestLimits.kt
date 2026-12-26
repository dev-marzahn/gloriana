package dev.marzahn.gloriana.logic.template.engine

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val generousPerCall = 5.seconds
internal val generousPerTask = 30.seconds

internal val generousEngine = ScriptEngine { limits ->
  val session = QuickJsScriptEngine().open(limits.copy(perCall = generousPerCall, perTask = generousPerTask))
  object : ScriptSession by session {
    override suspend fun regex(pattern: String, flags: String, text: String, limit: Duration) =
      session.regex(pattern, flags, text, generousPerCall)

    override suspend fun regexMatches(pattern: String, flags: String, text: String, limit: Duration) =
      session.regexMatches(pattern, flags, text, generousPerCall)
  }
}
