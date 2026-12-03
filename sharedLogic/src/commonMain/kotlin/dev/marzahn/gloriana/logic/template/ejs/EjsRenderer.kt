package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

class EjsRenderer internal constructor(private val engine: ScriptEngine, private val library: EjsLibrary) {
  fun forGeneration(context: EjsContext): EjsGeneration = EjsGeneration(engine, library, context)

  companion object {
    val limits = ScriptLimits(perCall = 50.milliseconds, perTask = 500.milliseconds, memoryBytes = 32L * 1024 * 1024)
  }
}

class EjsGeneration internal constructor(
  private val engine: ScriptEngine,
  private val library: EjsLibrary,
  private val context: EjsContext,
) : AutoCloseable {
  private var session: ScriptSession? = null
  private var broken: EjsError? = null

  suspend fun render(field: String, variables: Variables): EjsResult =
    if (EJS_TAG in field) renderTags(field, variables) else EjsResult.Rendered(field, emptyList())

  private suspend fun renderTags(field: String, variables: Variables): EjsResult {
    val started = started() ?: return EjsResult.Failed(field, checkNotNull(broken))
    val call = "gloriana.render(${Json.encodeToString(field)}, ${Json.encodeToString(variables.asJson())})"
    return when (val result = started.evaluate(call)) {
      is ScriptResult.Value -> Json.decodeFromString<RenderJson>(result.value).asResult(field)
      is ScriptResult.Stopped -> EjsResult.Failed(field, started.errorOf(result))
    }
  }

  override fun close() {
    session?.close()
  }

  private suspend fun started(): ScriptSession? = session ?: if (broken == null) opened() else null

  private suspend fun opened(): ScriptSession? {
    val opened = engine.open(EjsRenderer.limits)
    return when (val installed = opened.evaluate(installation())) {
      is ScriptResult.Value -> opened.also { session = it }
      is ScriptResult.Stopped -> null.also {
        broken = opened.errorOf(installed)
        opened.close()
      }
    }
  }

  private fun installation(): String =
    "${library.source()};\ngloriana.start(${Json.encodeToString(context.asJson())})"
}

private const val EJS_TAG = "<%"

private fun ScriptSession.errorOf(stopped: ScriptResult.Stopped): EjsError = when (stopped) {
  is ScriptResult.Failed -> EjsError.Threw(stopped.message.lineSequence().first(), line = null)
  ScriptResult.OutOfMemory -> EjsError.OutOfMemory
  ScriptResult.OutOfTime -> if (timeLeft.isPositive()) EjsError.FieldOutOfTime else EjsError.GenerationOutOfTime
}

private fun Variables.asJson(): String = Json.encodeToString(VariablesJson(chat, global))

@Serializable
private class VariablesJson(val chat: Map<String, String>, val global: Map<String, String>)

@Serializable
private class RenderJson(
  val text: String? = null,
  val writes: List<WriteJson> = emptyList(),
  val error: String? = null,
  val line: Int? = null,
) {
  fun asResult(field: String): EjsResult = when (text) {
    null -> EjsResult.Failed(field, EjsError.Threw(error.orEmpty(), line))
    else -> EjsResult.Rendered(text, writes.map { it.change })
  }
}

@Serializable
private enum class WriteScope(val variables: VariableScope) {
  @SerialName("local")
  Local(VariableScope.Chat),

  @SerialName("message")
  Message(VariableScope.Chat),

  @SerialName("global")
  Global(VariableScope.Global),
}

@Serializable
private class WriteJson(val scope: WriteScope, val name: String, val value: String? = null) {
  val change: VariableChange
    get() = value?.let { VariableChange.Set(scope.variables, name, it) } ?: VariableChange.Remove(scope.variables, name)
}
