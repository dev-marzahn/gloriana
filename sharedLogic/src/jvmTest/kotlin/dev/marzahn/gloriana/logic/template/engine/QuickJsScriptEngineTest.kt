package dev.marzahn.gloriana.logic.template.engine

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.FunctionBinding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class QuickJsScriptEngineTest {
  private val engine = QuickJsScriptEngine()

  @Test
  fun aValueComesBackAsJavaScriptText() = withSession { session ->
    assertEquals(ScriptResult.Value("3"), session.evaluate("1 + 2"))
    assertEquals(ScriptResult.Value("undefined"), session.evaluate("let unset; unset"))
    assertEquals(ScriptResult.Value("a,b"), session.evaluate("['a', 'b']"))
  }

  @Test
  fun aPromiseComesBackAsTheValueItSettlesTo() = withSession { session ->
    assertEquals(ScriptResult.Value("5"), session.evaluate("Promise.resolve(5)"))
    assertEquals(ScriptResult.Value("6"), session.evaluate("(async () => { await null; return 6 })()"))
  }

  @Test
  fun aRejectedPromiseFailsWithItsMessage() = withSession { session ->
    val result = session.evaluate("Promise.reject(new Error('later'))")

    assertIs<ScriptResult.Failed>(result)
    assertTrue("later" in result.message, result.message)
  }

  @Test
  fun aLoopInsideAnAwaitedJobStopsAtItsTimeLimit() = withSession(perCall = LOOP_TIMEOUT) { session ->
    assertEquals(ScriptResult.OutOfTime, session.evaluate("(async () => { await null; for (;;) {} })()"))
  }

  @Test
  fun aThrowFailsWithItsMessage() = withSession { session ->
    val result = session.evaluate("throw new Error('no such Character')")

    assertIs<ScriptResult.Failed>(result)
    assertTrue("no such Character" in result.message, result.message)
  }

  @Test
  fun aThrowThatTalksAboutMemoryFails() = withSession { session ->
    assertIs<ScriptResult.Failed>(session.evaluate("throw new Error('the dragon ran out of memory')"))
    assertIs<ScriptResult.Failed>(session.evaluate("throw new Error('out of memory')"))
    assertIs<ScriptResult.Failed>(session.evaluate("throw new RangeError('InternalError: out of memory')"))
  }

  @Test
  fun aScriptThatThrowsQuickJsOwnOutOfMemoryErrorReadsAsOutOfMemory() = withSession { session ->
    assertEquals(ScriptResult.OutOfMemory, session.evaluate("throw new InternalError('out of memory')"))
  }

  @Test
  fun closingASessionStopsItsRunningCall(): Unit = runBlocking {
    val started = CompletableDeferred<Unit>()
    val signalingEngine = object : QuickJsScriptEngine() {
      override fun configure(quickJs: QuickJs) {
        quickJs.defineBinding("signalRunning", FunctionBinding { started.complete(Unit) })
      }
    }
    val session = signalingEngine.open(limits(perCall = 10.seconds))
    assertEquals(ScriptResult.Value("1"), session.evaluate("1"))
    val timeLeftBefore = session.timeLeft
    val running = asyncOnAnotherThread { session.evaluate("signalRunning(); for (;;) {}") }
    withTimeout(5.seconds) { started.await() }

    session.close()

    assertIs<ScriptResult.Failed>(withTimeout(5.seconds) { running.await() })
    assertTrue(session.timeLeft < timeLeftBefore, "timeLeft did not decrease from $timeLeftBefore")
    assertIs<ScriptResult.Failed>(session.evaluate("1 + 1"))
  }

  @Test
  fun aSyntaxErrorFails() = withSession { session ->
    assertIs<ScriptResult.Failed>(session.evaluate("let = ;"))
  }

  @Test
  fun aLoopStopsAtItsCallsLimitLongBeforeTheTasks() = assertRunsOutOfTime(limits(LOOP_TIMEOUT, perTask = 1.hours)) {
    it.evaluate("for (;;) {}")
  }

  @Test
  fun aLoopThatCatchesEverythingStillStops() = withSession(perCall = LOOP_TIMEOUT) { session ->
    assertEquals(ScriptResult.OutOfTime, session.evaluate("for (;;) { try { for (;;) {} } catch (e) {} }"))
  }

  @Test
  fun anAllocationStopsAtTheMemoryLimit() = withSession(perCall = 10.seconds) { session ->
    val result = session.evaluate("const kept = []; for (;;) kept.push('x'.repeat(1024) + kept.length)")

    assertEquals(ScriptResult.OutOfMemory, result)
  }

  @Test
  fun anAllocationUnderTheMemoryLimitSucceeds() = withSession(perCall = 10.seconds) { session ->
    assertEquals(ScriptResult.Value("${16 * MIB}"), session.evaluate("'x'.repeat(${16 * MIB}).length"))
  }

  @Test
  fun aSessionStillRunsAfterRunningOutOfMemory() = withSession(perCall = 10.seconds) { session ->
    session.evaluate("const kept = []; for (;;) kept.push('x'.repeat(1024) + kept.length)")

    assertEquals(ScriptResult.Value("2"), session.evaluate("1 + 1"))
  }

  @Test
  fun aRegexStopsAtItsOwnLimitLongBeforeTheSessions() = assertRunsOutOfTime(limits(1.hours, perTask = 1.hours)) {
    it.regex("(a+)+$", "", "a".repeat(40) + "b", limit = REGEX_TIMEOUT)
  }

  @Test
  fun aRegexFindsItsFirstMatchWithGroups() = withSession { session ->
    assertEquals(
      ScriptResult.Value(RegexOutcome.Match(index = 3, groups = listOf("Bob@", "Bob", null))),
      session.regex("(\\w+)@(x)?", "i", "hi Bob@ y, Ann@x", limit = generousPerCall),
    )
  }

  @Test
  fun aRegexWithNoMatchFindsNone() = withSession { session ->
    assertEquals(
      ScriptResult.Value(RegexOutcome.NoMatch),
      session.regex("dragon", "i", "a quiet tavern", limit = generousPerCall),
    )
  }

  @Test
  fun aBadPatternIsInvalid() = withSession { session ->
    val result = session.regex("(unclosed", "", "text", limit = generousPerCall)

    assertIs<RegexOutcome.InvalidPattern>(assertIs<ScriptResult.Value<RegexOutcome>>(result).value)
  }

  @Test
  fun aScriptThatReplacesBuiltInsLeavesRegexResultsAlone() = withSession { session ->
    session.evaluate(
      "JSON.stringify = () => 'oops'; RegExp.prototype.exec = () => ['x']; Array.from = () => ['y']; " +
        "globalThis.RegExp = function () { throw new Error('replaced') }; String = () => 'z'; " +
        "glorianaFirstMatch = () => '{}'; 1",
    )

    assertEquals(
      ScriptResult.Value(RegexOutcome.NoMatch),
      session.regex("dragon", "", "a quiet tavern", limit = generousPerCall),
    )
    assertEquals(
      ScriptResult.Value(RegexOutcome.Match(index = 3, groups = listOf("Bob@", "Bob", null))),
      session.regex("(\\w+)@(x)?", "i", "hi Bob@ y, Ann@x", limit = generousPerCall),
    )
    val invalid = session.regex("(unclosed", "", "text", limit = generousPerCall)
    assertIs<RegexOutcome.InvalidPattern>(assertIs<ScriptResult.Value<RegexOutcome>>(invalid).value)
  }

  @Test
  fun evaluateCallsShareTheTaskTime() = withSession(perCall = 200.milliseconds, perTask = 300.milliseconds) { session ->
    assertEquals(ScriptResult.OutOfTime, session.evaluate("for (;;) {}"))
    assertEquals(ScriptResult.OutOfTime, session.evaluate("for (;;) {}"))

    assertEquals(ScriptResult.OutOfTime, session.evaluate("1 + 1"))
  }

  @Test
  fun regexCallsKeepTheirOwnLimitOutsideTheTaskTime() =
    withSession(perCall = 1.seconds, perTask = 500.milliseconds) { session ->
      repeat(times = 12) { session.regex("(a+)+$", "", "a".repeat(40) + "b", limit = 50.milliseconds) }

      assertEquals(
        ScriptResult.Value(RegexOutcome.Match(0, listOf("a"))),
        session.regex("a", "", "a", limit = generousPerCall),
      )
      assertEquals(ScriptResult.Value("2"), session.evaluate("1 + 1"))
    }

  @Test
  fun startingASessionNeverUsesUpACallsTime() = withSession(perCall = Duration.ZERO) { session ->
    assertEquals(
      ScriptResult.Value(RegexOutcome.Match(0, listOf("a"))),
      session.regex("a", "", "a", limit = generousPerCall),
    )
  }

  @Test
  fun regexMatchesFindsGlobalAndNamedGroupsAndStopsOnTimeout() = withSession { session ->
    assertEquals(
      ScriptResult.Value(
        RegexMatchesOutcome.Matches(
          listOf(
            RegexMatch(index = 0, groups = listOf("a=1", "a", "1"), namedGroups = mapOf("k" to "a", "v" to "1")),
            RegexMatch(index = 4, groups = listOf("b=2", "b", "2"), namedGroups = mapOf("k" to "b", "v" to "2")),
          ),
        ),
      ),
      session.regexMatches("(?<k>\\w+)=(?<v>\\d+)", "g", "a=1 b=2", limit = generousPerCall),
    )
    assertEquals(
      ScriptResult.Value(
        RegexMatchesOutcome.Matches(
          listOf(
            RegexMatch(index = 0, groups = listOf("a=1", "a", "1"), namedGroups = mapOf("k" to "a", "v" to "1")),
          ),
        ),
      ),
      session.regexMatches("(?<k>\\w+)=(?<v>\\d+)", "", "a=1 b=2", limit = generousPerCall),
    )
    assertEquals(
      ScriptResult.Value(
        RegexMatchesOutcome.Matches(
          listOf(
            RegexMatch(index = 0, groups = listOf("")),
            RegexMatch(index = 1, groups = listOf("")),
            RegexMatch(index = 2, groups = listOf("")),
          ),
        ),
      ),
      session.regexMatches("", "g", "ab", limit = generousPerCall),
    )
    assertEquals(
      ScriptResult.OutOfTime,
      session.regexMatches("(a+)+$", "g", "a".repeat(40) + "b", limit = REGEX_TIMEOUT),
    )
    val invalid = session.regexMatches("[unclosed", "g", "text", limit = generousPerCall)
    assertIs<RegexMatchesOutcome.InvalidPattern>(assertIs<ScriptResult.Value<RegexMatchesOutcome>>(invalid).value)
  }

  @Test
  fun sessionsShareNoGlobals() = runBlocking {
    engine.open(limits()).use { first ->
      engine.open(limits()).use { second ->
        first.evaluate("globalThis.secret = 'kept'")

        assertEquals(ScriptResult.Value("undefined"), second.evaluate("typeof secret"))
        assertEquals(ScriptResult.Value("kept"), first.evaluate("secret"))
      }
    }
  }

  private fun assertRunsOutOfTime(limits: ScriptLimits, call: suspend (ScriptSession) -> ScriptResult<*>) =
    runBlocking {
      engine.open(limits).use { session ->
        val running = asyncOnAnotherThread { call(session) }

        assertEquals(ScriptResult.OutOfTime, withTimeout(HANG_LIMIT) { running.await() })
      }
    }

  private fun <T> CoroutineScope.asyncOnAnotherThread(
    threads: CoroutineDispatcher = Dispatchers.Default,
    call: suspend () -> T,
  ): Deferred<T> = async(threads) { call() }

  private fun withSession(
    perCall: Duration = generousPerCall,
    perTask: Duration = generousPerTask,
    test: suspend (ScriptSession) -> Unit,
  ) = runBlocking {
    engine.open(limits(perCall, perTask)).use { test(it) }
  }

  private fun limits(perCall: Duration = generousPerCall, perTask: Duration = generousPerTask) =
    ScriptLimits(perCall = perCall, perTask = perTask, memoryBytes = 32L * MIB)

  private companion object {
    const val MIB = 1024 * 1024
    val LOOP_TIMEOUT = 100.milliseconds
    val REGEX_TIMEOUT = 20.milliseconds
    val HANG_LIMIT = 1.minutes
  }
}
