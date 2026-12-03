package dev.marzahn.gloriana.logic.template.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
  private val limits = ScriptLimits(perCall = 50.milliseconds, perTask = 20.seconds, memoryBytes = 32L * MIB)

  @Test
  fun theNativeLibraryLoadsAndEvaluates() = withSession(limits) { session ->
    assertEquals(ScriptResult.Value("3"), session.evaluate("1 + 2"))
    assertEquals(
      ScriptResult.Value(RegexOutcome.Match(index = 3, groups = listOf("Bob@", "Bob"))),
      session.regex("(\\w+)@", "i", "hi Bob@ y", limit = 20.milliseconds),
    )
  }

  @Test
  fun aLoopStopsAtItsTimeLimit() = withSession(limits) { session ->
    assertEquals(ScriptResult.OutOfTime, session.evaluate("for (;;) {}"))
  }

  @Test
  fun anAllocationStopsAtTheMemoryLimit() = withSession(limits.copy(perCall = 10.seconds)) { session ->
    assertEquals(
      ScriptResult.OutOfMemory,
      session.evaluate("const kept = []; for (;;) kept.push('x'.repeat(1024) + kept.length)"),
    )
    assertEquals(ScriptResult.Value("2"), session.evaluate("1 + 1"))
  }

  @Test
  fun aRegexStopsAtItsTimeout() = withSession(limits) { session ->
    assertEquals(ScriptResult.OutOfTime, session.regex("(a+)+$", "", CATASTROPHIC_TEXT, limit = 20.milliseconds))
  }

  @Test
  fun closingASessionStopsItsRunningCall(): Unit = runBlocking {
    val session = QuickJsScriptEngine(Dispatchers.Default).open(limits.copy(perCall = 10.seconds))
    val running = async(Dispatchers.Default) { session.evaluate("for (;;) {}") }
    delay(100.milliseconds)

    session.close()

    assertIs<ScriptResult.Failed>(withTimeout(5.seconds) { running.await() })
    assertIs<ScriptResult.Failed>(session.evaluate("1 + 1"))
  }

  private fun withSession(limits: ScriptLimits, test: suspend (ScriptSession) -> Unit) = runBlocking {
    QuickJsScriptEngine(Dispatchers.Default).open(limits).use { test(it) }
  }

  private companion object {
    const val MIB = 1024 * 1024
    val CATASTROPHIC_TEXT = "a".repeat(40) + "b"
  }
}
