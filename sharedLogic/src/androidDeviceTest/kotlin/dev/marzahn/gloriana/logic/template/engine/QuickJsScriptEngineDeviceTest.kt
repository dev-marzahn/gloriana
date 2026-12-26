package dev.marzahn.gloriana.logic.template.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class QuickJsScriptEngineDeviceTest {
  private val shortLimits = ScriptLimits(perCall = 50.milliseconds, perTask = 20.seconds, memoryBytes = 32L * MIB)
  private val generousLimits = shortLimits.copy(perCall = 10.seconds)

  @Test
  fun theNativeLibraryLoadsAndEvaluates() = withSession(generousLimits) { session ->
    assertEquals(ScriptResult.Value("3"), session.evaluate("1 + 2"))
    assertEquals(
      ScriptResult.Value(RegexOutcome.Match(index = 3, groups = listOf("Bob@", "Bob"))),
      session.regex("(\\w+)@", "i", "hi Bob@ y", limit = generousLimits.perCall),
    )
  }

  @Test
  fun aLoopStopsAtItsTimeLimit() = withSession(shortLimits) { session ->
    assertEquals(ScriptResult.OutOfTime, session.evaluate("for (;;) {}"))
  }

  @Test
  fun anAllocationStopsAtTheMemoryLimit() = withSession(generousLimits) { session ->
    assertEquals(
      ScriptResult.OutOfMemory,
      session.evaluate("const kept = []; for (;;) kept.push('x'.repeat(1024) + kept.length)"),
    )
    assertEquals(ScriptResult.Value("2"), session.evaluate("1 + 1"))
  }

  @Test
  fun aRegexStopsAtItsTimeout() = withSession(shortLimits) { session ->
    assertEquals(ScriptResult.OutOfTime, session.regex("(a+)+$", "", CATASTROPHIC_TEXT, limit = 20.milliseconds))
  }

  @Test
  fun closingASessionStopsItsRunningCall(): Unit = runBlocking {
    val started = CompletableDeferred<Unit>()
    val signalingEngine = object : QuickJsScriptEngine() {
      override fun configure(quickJs: QuickJs) {
        quickJs.defineBinding("signalRunning", FunctionBinding { started.complete(Unit) })
      }
    }
    val session = signalingEngine.open(generousLimits)
    val running = asyncOnAnotherThread { session.evaluate("signalRunning(); for (;;) {}") }
    withTimeout(5.seconds) { started.await() }

    session.close()

    assertIs<ScriptResult.Failed>(withTimeout(5.seconds) { running.await() })
    assertIs<ScriptResult.Failed>(session.evaluate("1 + 1"))
  }

  private fun withSession(limits: ScriptLimits, test: suspend (ScriptSession) -> Unit) = runBlocking {
    QuickJsScriptEngine().open(limits).use { test(it) }
  }

  private fun <T> CoroutineScope.asyncOnAnotherThread(
    threads: CoroutineDispatcher = Dispatchers.Default,
    call: suspend () -> T,
  ): Deferred<T> = async(threads) { call() }

  private companion object {
    const val MIB = 1024 * 1024
    val CATASTROPHIC_TEXT = "a".repeat(40) + "b"
  }
}
