package dev.marzahn.gloriana.logic.app

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

private const val MARKER = "marker-chat-text"

class ProblemLogTest {
  private fun failureQuotingTheMarker() = IOException(MARKER, IllegalStateException(MARKER)).apply {
    addSuppressed(IllegalArgumentException(MARKER))
  }

  private fun standardErrorOf(action: () -> Unit): String {
    val captured = ByteArrayOutputStream()
    val original = System.err
    PrintStream(captured, true, Charsets.UTF_8).use { stream ->
      System.setErr(stream)
      try {
        action()
      } finally {
        System.setErr(original)
      }
    }
    return captured.toString(Charsets.UTF_8)
  }

  @Test
  fun `an entry written directly names each type and holds the stack but no message`() {
    val entry = standardErrorOf { platformProblemLog.record("A row could not be saved", failureQuotingTheMarker()) }

    assertFalse(MARKER in entry, entry)
    assertContains(entry, "A row could not be saved")
    assertContains(entry, "java.io.IOException")
    assertContains(entry, "Caused by: java.lang.IllegalStateException")
    assertContains(entry, "Suppressed: java.lang.IllegalArgumentException")
    assertContains(entry, "failureQuotingTheMarker")
  }
}
