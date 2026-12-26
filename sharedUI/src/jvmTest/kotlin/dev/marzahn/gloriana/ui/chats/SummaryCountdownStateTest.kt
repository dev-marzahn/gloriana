package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummarySetupFingerprint
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlin.test.Test
import kotlin.test.assertEquals

class SummaryCountdownStateTest {
  private val tokensLeft = TokenCount(1_200, CountKind.Estimate)
  private val counting = SummaryCountdown(
    countedMessages = 28,
    threshold = 33,
    messagesUntilCut = 5,
    tokenLimit = 4_000,
    tokensUntilCut = tokensLeft,
    cutDue = false,
    snippetCount = 1,
    lastCoveredPosition = 6,
  )
  private val dueByTokens = counting.copy(tokensUntilCut = TokenCount(0, CountKind.Exact), cutDue = true)

  @Test
  fun `a token limit counts down beside the messages`() {
    assertEquals(SummaryCountdownState.Counting(5, tokensLeft), counting.stateWhen(running = false, failure = null))
  }

  @Test
  fun `a Snippet due by tokens alone is due though messages are left`() {
    assertEquals(SummaryCountdownState.Due, dueByTokens.stateWhen(running = false, failure = null))
  }

  @Test
  fun `a failure is overdue only while a Snippet is due`() {
    val failure = SummaryFailure.Failed
    assertEquals(SummaryCountdownState.Overdue, dueByTokens.stateWhen(running = false, failure))
    assertEquals(SummaryCountdownState.Counting(5, tokensLeft), counting.stateWhen(running = false, failure))
  }

  @Test
  fun `a cut-off summary stops the countdown whether or not a Snippet is due, until one is being written`() {
    val cutOff = SummaryFailure.CutOff(SummarySetupFingerprint("setup"))
    listOf(dueByTokens, counting).forEach { countdown ->
      assertEquals(SummaryCountdownState.Stopped, countdown.stateWhen(running = false, cutOff))
      assertEquals(SummaryCountdownState.Writing, countdown.stateWhen(running = true, cutOff))
    }
  }
}
