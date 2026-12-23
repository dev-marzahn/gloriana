package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.summary.SummaryCountdown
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
    assertEquals(SummaryCountdownState.Counting(5, tokensLeft), counting.stateWhen(running = false, failed = false))
  }

  @Test
  fun `a Snippet due by tokens alone is due though messages are left`() {
    assertEquals(SummaryCountdownState.Due, dueByTokens.stateWhen(running = false, failed = false))
  }

  @Test
  fun `a failure is overdue only while a Snippet is due`() {
    assertEquals(SummaryCountdownState.Overdue, dueByTokens.stateWhen(running = false, failed = true))
    assertEquals(SummaryCountdownState.Counting(5, tokensLeft), counting.stateWhen(running = false, failed = true))
  }
}
