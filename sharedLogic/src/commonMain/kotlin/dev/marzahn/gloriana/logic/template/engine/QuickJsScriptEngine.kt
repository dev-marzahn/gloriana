package dev.marzahn.gloriana.logic.template.engine

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.TimedValue
import kotlin.time.measureTimedValue

internal open class QuickJsScriptEngine(
  private val jobDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScriptEngine {
  override fun open(limits: ScriptLimits): ScriptSession {
    val quickJs = QuickJs.create(jobDispatcher)
    runCatching { quickJs.memoryLimit = limits.memoryBytes }.onFailure { failure ->
      quickJs.close()
      throw failure
    }
    configure(quickJs)
    return QuickJsSession(quickJs, limits)
  }

  protected open fun configure(quickJs: QuickJs) = Unit
}

private sealed interface CallBudget {
  data object ShareOfTask : CallBudget

  class OwnLimit(val limit: Duration) : CallBudget
}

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
  }.decodedOutcome()

  override suspend fun regexMatches(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexMatchesOutcome> = call(CallBudget.OwnLimit(limit)) {
    quickJs.evaluate<String>("$ALL_MATCHES(${jsString(pattern)}, ${jsString(flags)}, ${jsString(text)})")
  }.decodedOutcome()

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
    CallBudget.ShareOfTask -> timed(minOf(limits.perCall, timeLeft), body).also { spent += it.duration }.value
    is CallBudget.OwnLimit -> timed(budget.limit, body).value
  }

  private suspend fun keptIntrinsics(): ScriptResult<Unit> =
    if (intrinsicsKept) {
      ScriptResult.Value(Unit)
    } else {
      ran(timeoutMillis = NO_TIMEOUT) {
        quickJs.evaluate<Any?>(FIRST_MATCH_DEFINITION)
        intrinsicsKept = true
      }
    }

  private suspend fun <T> timed(allowed: Duration, body: suspend () -> T): TimedValue<ScriptResult<T>> {
    if (!allowed.isPositive()) return TimedValue(ScriptResult.OutOfTime, Duration.ZERO)
    val call = measureTimedValue { ran(allowed.inWholeMilliseconds.coerceAtLeast(1), body) }
    return if (call.value == ScriptResult.OutOfTime) call.copy(duration = maxOf(allowed, call.duration)) else call
  }

  private suspend fun <T> ran(timeoutMillis: Long, body: suspend () -> T): ScriptResult<T> {
    if (quickJs.isClosed) return ScriptResult.Failed(SESSION_CLOSED)
    quickJs.evaluationTimeoutMillis = timeoutMillis
    return try {
      ScriptResult.Value(body())
    } catch (failure: QuickJsException) {
      failure.toResult()
    } catch (cancelled: CancellationException) {
      closedDuringCall(cancelled)
    }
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

private const val NO_TIMEOUT = 0L

private const val SESSION_CLOSED = "The script session is closed."

private const val QUICKJS_OUT_OF_MEMORY = "InternalError: out of memory"

private const val FIRST_MATCH = "glorianaFirstMatch"
private const val ALL_MATCHES = "glorianaAllMatches"
private const val REGEX_CACHE_LIMIT = 1000

private val FIRST_MATCH_DEFINITION = """
  (() => {
    const NewRegExp = RegExp;
    const exec = Function.prototype.call.bind(RegExp.prototype.exec);
    const quote = JSON.stringify;
    const asText = String;
    const objectKeys = Object.keys;
    const cache = new Map();
    const mapHas = Function.prototype.call.bind(Map.prototype.has);
    const mapGet = Function.prototype.call.bind(Map.prototype.get);
    const mapSet = Function.prototype.call.bind(Map.prototype.set);
    const mapDelete = Function.prototype.call.bind(Map.prototype.delete);
    const mapKeys = Function.prototype.call.bind(Map.prototype.keys);
    const codePointAt = Function.prototype.call.bind(String.prototype.codePointAt);
    const compile = (pattern, flags) => {
      const key = flags + '\u0000' + pattern;
      if (mapHas(cache, key)) {
        const cached = mapGet(cache, key);
        mapDelete(cache, key);
        mapSet(cache, key, cached);
        cached.lastIndex = 0;
        return cached;
      }
      const compiled = new NewRegExp(pattern, flags);
      if (cache.size >= $REGEX_CACHE_LIMIT) {
        const oldest = mapKeys(cache).next().value;
        mapDelete(cache, oldest);
      }
      mapSet(cache, key, compiled);
      return compiled;
    };
    const formatGroups = (found) => {
      let groups = '';
      for (let i = 0; i < found.length; i++) {
        groups += (i === 0 ? '' : ',') + (found[i] === undefined ? 'null' : quote(found[i]));
      }
      return groups;
    };
    const formatNamed = (found) => {
      const named = found.groups;
      if (!named) return '{}';
      const keys = objectKeys(named);
      let out = '';
      for (let i = 0; i < keys.length; i++) {
        const k = keys[i];
        const v = named[k];
        out += (i === 0 ? '' : ',') + quote(k) + ':' + (v === undefined ? 'null' : quote(v));
      }
      return '{' + out + '}';
    };
    const firstMatch = (pattern, flags, input) => {
      let regex;
      try {
        regex = compile(pattern, flags);
      } catch (e) {
        return '{"kind":"invalid","message":' + quote(asText(e)) + '}';
      }
      const found = exec(regex, input);
      if (found === null) return '{"kind":"none"}';
      return '{"kind":"match","index":' + found.index + ',"groups":[' + formatGroups(found) + ']}';
    };
    const allMatches = (pattern, flags, input) => {
      let regex;
      try {
        regex = compile(pattern, flags);
      } catch (e) {
        return '{"kind":"invalid","message":' + quote(asText(e)) + '}';
      }
      let out = '';
      let count = 0;
      const push = (found) => {
        out += (count++ === 0 ? '' : ',') + '{"index":' + found.index + ',"groups":[' + formatGroups(found) + '],"namedGroups":' + formatNamed(found) + '}';
      };
      if (!regex.global) {
        const found = exec(regex, input);
        if (found !== null) push(found);
      } else {
        let found;
        while ((found = exec(regex, input)) !== null) {
          push(found);
          if (found[0].length === 0) {
            const next = regex.lastIndex;
            if (next >= input.length) break;
            const step = regex.unicode && codePointAt(input, next) > 0xFFFF ? 2 : 1;
            regex.lastIndex = next + step;
          }
        }
      }
      return '{"kind":"matches","matches":[' + out + ']}';
    };
    Object.defineProperty(globalThis, '$FIRST_MATCH', { value: firstMatch });
    Object.defineProperty(globalThis, '$ALL_MATCHES', { value: allMatches });
  })()
""".trimIndent()

private const val UNEXPECTED_SCRIPT_OUTPUT = "Unexpected script output."

private val outcomes = Json { classDiscriminator = "kind" }

private inline fun <reified T> ScriptResult<String>.decodedOutcome(): ScriptResult<T> = when (this) {
  is ScriptResult.Value -> try {
    ScriptResult.Value(outcomes.decodeFromString<T>(value))
  } catch (_: SerializationException) {
    ScriptResult.Failed(UNEXPECTED_SCRIPT_OUTPUT)
  }
  is ScriptResult.Stopped -> this
}

private fun jsString(value: String): String = Json.encodeToString(value)
