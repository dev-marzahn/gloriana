package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.connection.api.HostModel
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
  fun theHostsContextSizeSetsTheBudget() {
    val read = fields.copy(hostContextTokens = 200_000)

    assertEquals(200_000, read.contextSize)
    assertEquals(200_000 - LARGEST_REPLY_RESERVE, read.promptBudget)
  }

  @Test
  fun aSmallContextReservesAQuarterForTheReplyAndKeepsTheRestForThePrompt() {
    val small = fields.copy(hostContextTokens = 4_096)

    assertEquals(1_024, small.replyReserve)
    assertEquals(3_072, small.promptBudget)
  }

  @Test
  fun anotherModelClearsTheHostsContextSizeAndTheSameOneRetypedKeepsIt() {
    val read = fields.copy(hostContextTokens = 200_000)

    assertNull(read.withModel("other").hostContextTokens)
    assertEquals(200_000, read.withModel(" m ").hostContextTokens)
  }

  @Test
  fun aFetchedListSetsOrClearsTheChosenModelsContextSizeAndLeavesItWhenTheModelIsNotListed() {
    val listed = listOf(HostModel("m", "Model", 32_768), HostModel("bare", null, null))

    assertEquals(32_768, fields.withContextSizeFrom(listed).hostContextTokens)
    val bare = fields.copy(model = "bare", hostContextTokens = 9)
    assertNull(bare.withContextSizeFrom(listed).hostContextTokens)
    val unlisted = fields.copy(model = "typed", hostContextTokens = 9)
    assertEquals(unlisted, unlisted.withContextSizeFrom(listed))
  }

  @Test
  fun pickingAModelThenFetchingSetsThatModelsSize() {
    val listed = listOf(HostModel("big", null, 200_000))

    val picked = fields.copy(hostContextTokens = 8_192).withModel("big").withContextSizeFrom(listed)

    assertEquals(200_000, picked.hostContextTokens)
  }
}
