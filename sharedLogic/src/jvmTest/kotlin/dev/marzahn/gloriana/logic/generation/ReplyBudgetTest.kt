package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.prompt.contextFor
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createDirectories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val GREETING = "Hello, User. I am Ada."
private const val CONSTANT_USAGE_REPLIES = 21
private val withoutUsage: (ConnectionFields) -> ConnectionFields = { it.copy(includeUsage = false) }

class ReplyBudgetTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private suspend fun messages(chat: Chat): List<ChatMessage> = harness.library.repository.messages(chat.id).first()

  private suspend fun factorOf(chat: Chat): TokenFactor? =
    harness.tokenFactors.factor(assertNotNull(chat.connectionId))

  private suspend fun replied(chat: Chat, text: String = "Hello, {{char}}."): Uuid {
    val replyId = harness.sent(chat.id, text)
    harness.settled(chat.id)
    return replyId
  }

  private suspend fun assembledFor(chat: Chat, replyId: Uuid): AssembledPrompt {
    val material = (harness.preparation.prepare(chat.id) as Preparation.Ready).material
    val history = messages(chat).filterNot { it.id == replyId }
    val ask = PromptAsk.NextReply
    return harness.assembly.assemble(
      material.prompt, history, ask, fixedMoment, chat.id, material.target, Variables.None,
    )
  }

  private suspend fun twoExchanges(chat: Chat): Pair<List<ChatMessage>, AssembledPrompt> {
    replied(chat, "First.")
    val storedBefore = messages(chat)
    val replyId = replied(chat, "Second.")
    return storedBefore to assembledFor(chat, replyId)
  }

  private fun sectionsJoinedEqualTheRequest(format: ApiFormat) = runBlocking {
    val sent = CopyOnWriteArrayList<List<PromptSection>>()
    val recording: (ModelApi) -> ModelApi = { api ->
      ModelApi { sections, connection ->
        sent += sections
        api.reply(sections, connection)
      }
    }
    ReplyHarness(directory.resolve("recorded").createDirectories(), modelApi = recording).use { recorded ->
      val chat = recorded.chat(format = format, description = "{{char}} keeps a lighthouse.")
      recorded.sent(chat.id)
      recorded.settled(chat.id)

      val joined = sent.single().joinToString("\n\n") { it.text }
      assertEquals(promptText(recorded.stub.recordedRequests().single()), joined)
    }
  }

  @Test
  fun anthropicMessagesSectionsJoinedEqualTheRequest() = sectionsJoinedEqualTheRequest(ApiFormat.AnthropicMessages)

  @Test
  fun chatCompletionsSectionsJoinedEqualTheRequest() = sectionsJoinedEqualTheRequest(ApiFormat.OpenAiChatCompletions)

  @Test
  fun responsesSectionsJoinedEqualTheRequest() = sectionsJoinedEqualTheRequest(ApiFormat.OpenAiResponses)

  @Test
  fun aChatOverTheBudgetLeavesTheOldestMessagesOutOfTheRequestAndKeepsThemStored() = runBlocking {
    val whole = twoExchanges(harness.chat(fields = withoutUsage)).second
    val chat = harness.chat { withoutUsage(it).copy(hostContextTokens = contextFor(whole.total.tokens - 1)) }

    val (storedBefore, prompt) = twoExchanges(chat)

    val sent = harness.stub.recordedRequests().takeLast(2).map { it.getValue("body").jsonObject.texts("messages") }

    assertTrue(GREETING in sent.first())
    assertTrue(GREETING !in sent.last())
    assertEquals("Second.", sent.last().last())
    assertTrue(prompt.dropped.isNotEmpty())
    assertEquals(GREETING, prompt.dropped.first().section.text)
    val storedAfter = messages(chat).take(storedBefore.size)
    assertEquals(storedBefore.map { it.id to it.shown }, storedAfter.map { it.id to it.shown })
  }

  @Test
  fun anEstimatedPromptMovesTheFactorTowardsTheReportedUsage() = runBlocking {
    val chat = harness.chat()

    replied(chat)

    val factor = assertNotNull(factorOf(chat))
    assertTrue(factor.value < TokenFactor.Neutral.value, "The stub reports fewer prompt tokens than estimated: $factor")
  }

  @Test
  fun aHostReportingAConstantUsageStopsTheFactorAtItsBoundAndTrimmingStillFires() = runBlocking {
    val whole = twoExchanges(harness.chat(fields = withoutUsage)).second
    val chat = harness.chat { it.copy(hostContextTokens = contextFor(whole.total.tokens - 1)) }

    repeat(CONSTANT_USAGE_REPLIES) { replied(chat, "Reply $it.") }
    val replyId = replied(chat, "Last.")

    assertTrue(assembledFor(chat, replyId).dropped.isNotEmpty())
    assertEquals(TokenFactor.Bounds.start, assertNotNull(factorOf(chat)).value)
  }

  @Test
  fun aReplyWithoutUsageLeavesTheFactor() = runBlocking {
    val chat = harness.chat(fields = withoutUsage)

    replied(chat)

    assertEquals(TokenFactor.Neutral, factorOf(chat))
  }

  @Test
  fun anExactCountLeavesTheFactor() = runBlocking {
    val chat = harness.chat { it.copy(model = "gpt-4o") }

    replied(chat)

    assertEquals(TokenFactor.Neutral, factorOf(chat))
  }
}
