package dev.marzahn.gloriana.logic.connection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContextSizeTest {
  private val fields =
    ConnectionFields(name = "Host", format = ApiFormat.OpenAiChatCompletions, baseUrl = "", model = "m")

  @Test
  fun withNoContextSizeFromTheHostTheBudgetUsesTheFixedSize() {
    assertEquals(FALLBACK_CONTEXT_SIZE, fields.contextSize)
    assertEquals(FALLBACK_CONTEXT_SIZE - LARGEST_REPLY_RESERVE, fields.promptBudget)
  }

  @Test
  fun theHostsContextSizeForTheChosenModelSetsTheBudget() {
    val read = fields.copy(hostContextSize = HostContextSize("m", 200_000))

    assertEquals(200_000, read.contextSize)
    assertEquals(200_000 - LARGEST_REPLY_RESERVE, read.promptBudget)
  }

  @Test
  fun aContextSizeReadForAnotherModelIsNotUsed() {
    val retyped = fields.copy(hostContextSize = HostContextSize("other", 200_000))

    assertEquals(FALLBACK_CONTEXT_SIZE, retyped.contextSize)
  }

  @Test
  fun aSmallContextReservesAQuarterForTheReplyAndKeepsTheRestForThePrompt() {
    val small = fields.copy(hostContextSize = HostContextSize("m", 4_096))

    assertEquals(1_024, small.replyReserve)
    assertEquals(3_072, small.promptBudget)
  }

  @Test
  fun aFetchedListSetsOrClearsTheChosenModelsContextSizeAndLeavesItWhenTheModelIsNotListed() {
    val listed = listOf(HostModel("m", "Model", 32_768), HostModel("bare", null, null))

    assertEquals(HostContextSize("m", 32_768), fields.withContextSizeFrom(listed).hostContextSize)
    val bare = fields.copy(model = "bare", hostContextSize = HostContextSize("bare", 9))
    assertNull(bare.withContextSizeFrom(listed).hostContextSize)
    val unlisted = fields.copy(model = "typed", hostContextSize = HostContextSize("typed", 9))
    assertEquals(unlisted, unlisted.withContextSizeFrom(listed))
  }
}
