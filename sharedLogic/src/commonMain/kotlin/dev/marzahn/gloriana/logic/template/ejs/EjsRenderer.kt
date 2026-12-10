package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.template.engine.RegexMatchesOutcome
import dev.marzahn.gloriana.logic.template.engine.RegexOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class EjsRenderer internal constructor(private val engine: ScriptEngine, private val library: EjsLibrary) {
  fun forGeneration(context: EjsContext): EjsGeneration = EjsGeneration(engine, library, context)

  suspend fun hasError(template: String, context: EjsContext, variables: Variables): Boolean =
    EJS_TAG in template && forGeneration(context).use { it.render(template, variables) } is EjsResult.Failed

  companion object {
    val limits = ScriptLimits(perCall = 50.milliseconds, perTask = 500.milliseconds, memoryBytes = 32L * 1024 * 1024)
  }
}

private sealed interface GenerationRuntime {
  data object Unopened : GenerationRuntime

  class KeysOnly(val session: ScriptSession) : GenerationRuntime

  sealed interface Installed : GenerationRuntime

  class Templating(val session: ScriptSession) : Installed

  class TemplatesBroken(val error: EjsError, val keysOnly: ScriptSession) : Installed
}

class EjsGeneration internal constructor(
  private val engine: ScriptEngine,
  private val library: EjsLibrary,
  private val context: EjsContext,
) : AutoCloseable {
  private var runtime: GenerationRuntime = GenerationRuntime.Unopened

  suspend fun regex(pattern: String, flags: String, text: String, limit: Duration): ScriptResult<RegexOutcome> =
    sessionForKeys().regex(pattern, flags, text, limit)

  suspend fun regexMatches(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexMatchesOutcome> = sessionForKeys().regexMatches(pattern, flags, text, limit)

  suspend fun render(field: String, variables: Variables): EjsResult =
    if (EJS_TAG in field) renderTags(field, variables) else EjsResult.Rendered(field, emptyList())

  private suspend fun renderTags(field: String, variables: Variables): EjsResult {
    val session = when (val installed = installed()) {
      is GenerationRuntime.Templating -> installed.session
      is GenerationRuntime.TemplatesBroken -> return EjsResult.Failed(field, installed.error)
    }
    val call = "gloriana.render(${Json.encodeToString(field)}, ${Json.encodeToString(variables.asJson())})"
    return when (val result = session.evaluate(call)) {
      is ScriptResult.Value -> renderedFrom(result.value, field)
      is ScriptResult.Stopped -> EjsResult.Failed(field, session.errorOf(result))
    }
  }

  override fun close() {
    when (val state = runtime) {
      GenerationRuntime.Unopened -> Unit
      is GenerationRuntime.KeysOnly -> state.session.close()
      is GenerationRuntime.Templating -> state.session.close()
      is GenerationRuntime.TemplatesBroken -> state.keysOnly.close()
    }
  }

  private fun sessionForKeys(): ScriptSession = when (val state = runtime) {
    GenerationRuntime.Unopened -> opened().also { runtime = GenerationRuntime.KeysOnly(it) }
    is GenerationRuntime.KeysOnly -> state.session
    is GenerationRuntime.Templating -> state.session
    is GenerationRuntime.TemplatesBroken -> state.keysOnly
  }

  private suspend fun installed(): GenerationRuntime.Installed = when (val state = runtime) {
    is GenerationRuntime.Installed -> state
    GenerationRuntime.Unopened -> installedIn(opened())
    is GenerationRuntime.KeysOnly -> installedIn(state.session)
  }.also { runtime = it }

  private suspend fun installedIn(session: ScriptSession): GenerationRuntime.Installed =
    when (val installation = session.evaluate(installation())) {
      is ScriptResult.Value -> GenerationRuntime.Templating(session)
      is ScriptResult.Stopped -> {
        val error = session.errorOf(installation)
        session.close()
        GenerationRuntime.TemplatesBroken(error, keysOnly = opened())
      }
    }

  private fun opened(): ScriptSession = engine.open(EjsRenderer.limits)

  private fun installation(): String =
    "${library.source()};\ngloriana.start(${Json.encodeToString(context.asJson())})"
}

private fun renderedFrom(json: String, field: String): EjsResult = try {
  Json.decodeFromString<RenderJson>(json).asResult(field)
} catch (unreadable: SerializationException) {
  EjsResult.Failed(field, EjsError.Threw(unreadable.message.orEmpty().lineSequence().first(), line = null))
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
