package dev.marzahn.gloriana.ui.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SummaryMatchSnippetTest {
  @Test
  fun emptySummaryReturnsEmpty() {
    assertEquals("", summaryMatchSnippet("   \n\t  ", "lantern"))
  }

  @Test
  fun shortSummaryCollapsesWhitespaceAndStaysUntrimmed() {
    assertEquals(
      "The lantern shone at dawn.",
      summaryMatchSnippet("  The   lantern\nshone\tat dawn. ", "lantern"),
    )
  }

  @Test
  fun longSummaryWithEarlyOrMissingMatchTrimsOnlyTheEnd() {
    val text = "The lantern shone " + "word ".repeat(30)
    val early = summaryMatchSnippet(text, "lantern", maxChars = 40)
    assertFalse(early.startsWith("…"))
    assertTrue(early.endsWith("…"))
    assertTrue(early.startsWith("The lantern shone"))

    val missing = summaryMatchSnippet(text, "nonexistent", maxChars = 40)
    assertFalse(missing.startsWith("…"))
    assertTrue(missing.endsWith("…"))
  }

  @Test
  fun deepMatchAddsLeadingAndTrailingEllipses() {
    val text = "A".repeat(50) + " harbor beacon at midnight " + "B".repeat(120)
    val snippet = summaryMatchSnippet(text, "beacon", maxChars = 60)
    assertTrue(snippet.startsWith("…"))
    assertTrue(snippet.endsWith("…"))
    assertTrue(snippet.contains("beacon"))
  }

  @Test
  fun findMatchStartFallsBackToEarliestMatchingTokenCaseInsensitively() {
    val text = "They crossed the stone bridge beside the lantern."
    assertEquals(text.indexOf("bridge"), findMatchStart(text, "LANTERN bridge"))
    assertEquals(-1, findMatchStart(text, ""))
    assertEquals(-1, findMatchStart(text, "absent missing"))
  }
}
