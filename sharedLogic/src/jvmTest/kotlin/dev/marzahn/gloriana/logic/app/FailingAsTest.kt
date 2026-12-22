package dev.marzahn.gloriana.logic.app

import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

private const val CHAT_TEXT = "marker-chat-text"
private const val KEY = "marker-key"
private const val HEADER_VALUE = "marker-header-value"

class FailingAsTest {
  private fun failureQuotingSecrets() = IOException(CHAT_TEXT, IllegalStateException(KEY)).apply {
    addSuppressed(IllegalArgumentException(HEADER_VALUE))
  }

  private fun failingRead(failure: Throwable): Flow<String> = flow {
    emit("read")
    throw failure
  }

  private fun assertNamesTheTypesOnly(entry: String) {
    assertContains(entry, "java.io.IOException\n")
    assertContains(entry, "Caused by: java.lang.IllegalStateException\n")
    assertContains(entry, "failureQuotingSecrets")
    listOf(CHAT_TEXT, KEY, HEADER_VALUE).forEach { assertFalse(it in entry, entry) }
  }

  @Test
  fun `a failure replaced by a value leaves one entry with its types and stack but no message`() = runTest {
    RecordedFallbacks().use { fallbacks ->
      assertEquals("fallback", failingAs("fallback") { throw failureQuotingSecrets() })

      assertNamesTheTypesOnly(fallbacks.entries.single())
    }
  }

  @Test
  fun `a failed flow emits the fallback and leaves one entry with no message`() = runTest {
    RecordedFallbacks().use { fallbacks ->
      assertEquals(listOf("read", "fallback"), failingRead(failureQuotingSecrets()).fallingBackTo("fallback").toList())

      assertNamesTheTypesOnly(fallbacks.entries.single())
    }
  }

  @Test
  fun `a full storage gets its own fallback and still leaves one entry`() = runTest {
    RecordedFallbacks().use { fallbacks ->
      val result = failingAs("failed", storageFull = "full") { throw IOException("No space left on device") }

      assertEquals("full", result)
      assertContains(fallbacks.entries.single(), "java.io.IOException\n")
    }
  }

  @Test
  fun `a cancellation is thrown on and leaves no entry`() = runTest {
    RecordedFallbacks().use { fallbacks ->
      assertFailsWith<CancellationException> { failingAs("fallback") { throw CancellationException("left") } }
      assertFailsWith<CancellationException> {
        failingRead(CancellationException("left")).fallingBackTo("fallback").toList()
      }
      assertFailsWith<CancellationException> { fallingBackTo("fallback") { throw CancellationException("left") } }

      assertEquals(emptyList(), fallbacks.entries)
    }
  }

  @Test
  fun `a handler that records the failure itself leaves the only entry`() = runTest {
    val ownEntries = mutableListOf<String>()
    val log = ProblemLog { message, _ -> ownEntries += message }
    RecordedFallbacks().use { fallbacks ->
      failingAs({ cause -> log.record("The row could not be saved", cause) }) { throw IOException("refused") }

      assertEquals(listOf("The row could not be saved"), ownEntries + fallbacks.entries)
    }
  }

  @Test
  fun `causes that form a loop still leave an entry`() = runTest {
    val failure = IOException("outer")
    failure.initCause(IllegalStateException("inner", failure))

    RecordedFallbacks().use { fallbacks ->
      failingAs(Unit) { throw failure }
      assertEquals("failed", failingAs("failed", storageFull = "full") { throw failure })

      assertEquals(2, fallbacks.entries.size)
    }
  }

  @Test
  fun `a fallback goes to the log the running graph binds`() = runTest {
    val graphEntries = mutableListOf<Throwable>()
    val graph = koinApplication {
      modules(problemLogModule, module { single { ProblemLog { _, cause -> graphEntries += cause } } })
    }
    failingAs(Unit) { throw IOException("refused") }
    graph.close()
    failingAs(Unit) { throw IOException("refused after the graph closed") }

    assertEquals(1, graphEntries.size)
  }
}
