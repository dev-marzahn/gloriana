package dev.marzahn.gloriana.logic.template.engine

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class QuickJsScriptEngine(private val jobDispatcher: CoroutineDispatcher) : ScriptEngine {
  override fun open(limits: ScriptLimits): ScriptSession {
    val quickJs = QuickJs.create(jobDispatcher)
    runCatching { quickJs.memoryLimit = limits.memoryBytes }.onFailure { failure ->
      quickJs.close()
      throw failure
    }
    return QuickJsSession(quickJs, limits)
  }
}

private class QuickJsSession(private val quickJs: QuickJs, private val limits: ScriptLimits) : ScriptSession {
  private val oneCallAtATime = Mutex()
  private var spent = Duration.ZERO

  override val timeLeft: Duration get() = limits.perTask - spent

  override suspend fun evaluate(source: String): ScriptResult<String> = run(limits.perCall) {
    quickJs.evaluate<String>("String(await (0, eval)(${jsString(source)}))")
  }

  override suspend fun regex(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexMatch?> = run(limit) {
    quickJs.evaluate<String?>(firstMatchAsJson(pattern, flags, text))?.let(::regexMatchOf)
  }

  override fun close() {
    quickJs.close()
  }

  private suspend fun <T> run(limit: Duration, call: suspend () -> T): ScriptResult<T> = oneCallAtATime.withLock {
    val allowed = minOf(limit, timeLeft)
    if (quickJs.isClosed) return@withLock ScriptResult.Failed(SESSION_CLOSED)
    if (!allowed.isPositive()) return@withLock ScriptResult.OutOfTime
    quickJs.evaluationTimeoutMillis = allowed.inWholeMilliseconds.coerceAtLeast(1)
    val started = TimeSource.Monotonic.markNow()
    val result = try {
      ScriptResult.Value(call())
    } catch (failure: QuickJsException) {
      failure.toResult()
    } catch (cancelled: CancellationException) {
      closedDuringCall(cancelled)
    }
    spent += if (result == ScriptResult.OutOfTime) maxOf(allowed, started.elapsedNow()) else started.elapsedNow()
    result
  }

  private fun QuickJsException.toResult(): ScriptResult<Nothing> = when {
    quickJs.isClosed -> ScriptResult.Failed(SESSION_CLOSED)
    this is QuickJsInterruptedException -> ScriptResult.OutOfTime
    message.orEmpty().lineSequence().first() == QUICKJS_OUT_OF_MEMORY -> ScriptResult.OutOfMemory
    else -> ScriptResult.Failed(message.orEmpty())
  }

  private suspend fun closedDuringCall(cancelled: CancellationException): ScriptResult<Nothing> {
    currentCoroutineContext().ensureActive()
    if (!quickJs.isClosed) throw cancelled
    return ScriptResult.Failed(SESSION_CLOSED)
  }
}

private const val SESSION_CLOSED = "The script session is closed."

private const val QUICKJS_OUT_OF_MEMORY = "InternalError: out of memory"

private fun jsString(value: String): String = Json.encodeToString(value)

private fun firstMatchAsJson(pattern: String, flags: String, text: String): String =
  "(() => { const m = new RegExp(${jsString(pattern)}, ${jsString(flags)}).exec(${jsString(text)}); " +
    "return m === null ? null : JSON.stringify([m.index, Array.from(m)]); })()"

private fun regexMatchOf(json: String): RegexMatch {
  val (index, groups) = Json.parseToJsonElement(json).jsonArray
  return RegexMatch(
    index = index.jsonPrimitive.int,
    groups = groups.jsonArray.map { group -> if (group is JsonNull) null else group.jsonPrimitive.content },
  )
}
