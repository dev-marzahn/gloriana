package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.generousPerCall
import dev.marzahn.gloriana.logic.template.engine.generousPerTask
import kotlinx.coroutines.Dispatchers
import kotlin.time.Duration

internal fun timedEjs(perCall: Duration, perTask: Duration): EjsRenderer {
  val engine = QuickJsScriptEngine(Dispatchers.Default)
  return EjsRenderer(
    ScriptEngine { limits -> engine.open(limits.copy(perCall = perCall, perTask = perTask)) },
    ResourceEjsLibrary,
  )
}

internal val ejsInTests = timedEjs(perCall = generousPerCall, perTask = generousPerTask)
