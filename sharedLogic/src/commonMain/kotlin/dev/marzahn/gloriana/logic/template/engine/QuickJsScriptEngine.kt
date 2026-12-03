package dev.marzahn.gloriana.logic.template.engine

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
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

private sealed interface CallBudget {
  data object ShareOfTask : CallBudget

  class OwnLimit(val limit: Duration) : CallBudget
}

private class TimedCall<out T>(val result: ScriptResult<T>, val took: Duration)

private class QuickJsSession(private val quickJs: QuickJs, private val limits: ScriptLimits) : ScriptSession {
  private val oneCallAtATime = Mutex()
  private var spent = Duration.ZERO
  private var intrinsicsKept = false

  override val timeLeft: Duration get() = limits.perTask - spent

  override suspend fun evaluate(source: String): ScriptResult<String> = call(CallBudget.ShareOfTask) {
    quickJs.evaluate<String>("String(await (0, eval)(${jsString(source)}))")
  }

  override suspend fun regex(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexOutcome> = call(CallBudget.OwnLimit(limit)) {
    quickJs.evaluate<String>("$FIRST_MATCH(${jsString(pattern)}, ${jsString(flags)}, ${jsString(text)})")
  }.decoded()

  override fun close() {
    quickJs.close()
  }

  private suspend fun <T> call(budget: CallBudget, body: suspend () -> T): ScriptResult<T> = oneCallAtATime.withLock {
    when (val kept = keptIntrinsics()) {
      is ScriptResult.Stopped -> kept
      is ScriptResult.Value -> budgeted(budget, body)
    }
  }

  private suspend fun <T> budgeted(budget: CallBudget, body: suspend () -> T): ScriptResult<T> = when (budget) {
    CallBudget.ShareOfTask -> timed(minOf(limits.perCall, timeLeft), body).also { spent += it.took }.result
    is CallBudget.OwnLimit -> timed(budget.limit, body).result
  }

  private suspend fun keptIntrinsics(): ScriptResult<Unit> =
    if (intrinsicsKept) {
      ScriptResult.Value(Unit)
    } else {
      timed(limits.perCall) {
        quickJs.evaluate<Any?>(FIRST_MATCH_DEFINITION)
        intrinsicsKept = true
      }.result
    }

  private suspend fun <T> timed(allowed: Duration, body: suspend () -> T): TimedCall<T> {
    val refused = when {
      quickJs.isClosed -> ScriptResult.Failed(SESSION_CLOSED)
      !allowed.isPositive() -> ScriptResult.OutOfTime
      else -> null
    }
    if (refused != null) return TimedCall(refused, Duration.ZERO)
    quickJs.evaluationTimeoutMillis = allowed.inWholeMilliseconds.coerceAtLeast(1)
    val started = TimeSource.Monotonic.markNow()
    val result = try {
      ScriptResult.Value(body())
    } catch (failure: QuickJsException) {
      failure.toResult()
    } catch (cancelled: CancellationException) {
      closedDuringCall(cancelled)
    }
    val took = started.elapsedNow()
    return TimedCall(result, if (result == ScriptResult.OutOfTime) maxOf(allowed, took) else took)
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

private const val FIRST_MATCH = "glorianaFirstMatch"

private val FIRST_MATCH_DEFINITION = """
  (() => {
    const NewRegExp = RegExp;
    const exec = Function.prototype.call.bind(RegExp.prototype.exec);
    const quote = JSON.stringify;
    const asText = String;
    const firstMatch = (pattern, flags, input) => {
      let regex;
      try {
        regex = new NewRegExp(pattern, flags);
      } catch (e) {
        return '{"kind":"invalid","message":' + quote(asText(e)) + '}';
      }
      const found = exec(regex, input);
      if (found === null) return '{"kind":"none"}';
      let groups = '';
      for (let i = 0; i < found.length; i++) {
        groups += (i === 0 ? '' : ',') + (found[i] === undefined ? 'null' : quote(found[i]));
      }
      return '{"kind":"match","index":' + found.index + ',"groups":[' + groups + ']}';
    };
    Object.defineProperty(globalThis, '$FIRST_MATCH', { value: firstMatch });
  })()
""".trimIndent()

private val outcomes = Json { classDiscriminator = "kind" }

private fun ScriptResult<String>.decoded(): ScriptResult<RegexOutcome> = when (this) {
  is ScriptResult.Value -> try {
    ScriptResult.Value(outcomes.decodeFromString<RegexOutcome>(value))
  } catch (unreadable: SerializationException) {
    ScriptResult.Failed(unreadable.message.orEmpty())
  }
  is ScriptResult.Stopped -> this
}

private fun jsString(value: String): String = Json.encodeToString(value)
