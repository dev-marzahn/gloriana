package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.variables.VariableWrite
import dev.marzahn.gloriana.logic.variables.VariableWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val WRITTEN_BY_THE_PROMPT = "{{incvar::turns}}{{setglobalvar::weather::rain}}"
private const val COUNTED_BY_THE_PROMPT = "{{incglobalvar::visits}}"
private const val SET_BY_EJS = "<% setvar('mood', 'calm'); setvar('weather', 'rain', 'global') %>Ada"

class ReplyVariablesTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }
  private val variables get() = harness.library.variables

  @AfterEach
  fun close() = harness.close()

  private suspend fun replied(chatId: Uuid, text: String): String {
    harness.sent(chatId, text)
    harness.settled(chatId)
    return harness.library.messages(chatId).last { it.role == MessageRole.User }.shown.text
  }

  @Test
  fun aChatVariableReadsBackInItsChatOnlyAndAGlobalOneInEveryChat() = runBlocking {
    val first = harness.chat()
    val second = harness.chat()

    assertEquals("Hi.", replied(first.id, "{{setvar::mood::calm}}{{setglobalvar::visits::1}}Hi."))

    assertEquals("[calm] [1]", replied(first.id, "[{{getvar::mood}}] [{{getglobalvar::visits}}]"))
    assertEquals("[] [1]", replied(second.id, "[{{getvar::mood}}] [{{getglobalvar::visits}}]"))
    assertEquals(mapOf("mood" to "calm"), variables.chat(first.id))
    assertEquals(emptyMap(), variables.chat(second.id))
    assertEquals(mapOf("visits" to "1"), variables.global())
  }

  @Test
  fun aGreetingsVariablesAreSetWhenTheChatOpensAndItsNextPromptReadsThem() = runBlocking {
    val earlier = harness.chat()
    variables.write(earlier.id, VariableWrites(global = mapOf("visits" to VariableWrite.Set("5"))))

    val chat = harness.chat(
      greeting = "{{setvar::mood::calm}}Visit {{incglobalvar::visits}}, {{getvar::mood}}.",
      description = "[{{getvar::mood}}|{{getglobalvar::visits}}]",
    )

    assertEquals("Visit 6, calm.", harness.library.messages(chat.id).single().shown.text)
    assertEquals(mapOf("mood" to "calm"), variables.chat(chat.id))
    assertEquals(mapOf("visits" to "6"), variables.global())
    replied(chat.id, "Hi.")
    assertContains(promptText(harness.stub.recordedRequests().last()), "[calm|6]")
  }

  @Test
  fun ejsWithMacrosFixtureGreetingRendersAndIsSentRenderedToStubHost() = runBlocking {
    val fixture = RenderingFixtures.byName("ejs-with-macros")
    val golden = RenderingFixtures.golden("ejs-with-macros")
    val data = fixture.card.getValue("data").jsonObject
    val connectionId = harness.connected()
    val character = harness.library.character(
      name = data.getValue("name").jsonPrimitive.content,
      firstMessage = data.getValue("first_mes").jsonPrimitive.content,
      description = data.getValue("description").jsonPrimitive.content,
    )
    val chat = harness.library.started(harness.library.newChat(character).copy(connectionId = connectionId))

    assertEquals(golden.greetingText, harness.library.messages(chat.id).single().shown.text)
    replied(chat.id, "Status check.")

    val sent = promptText(harness.stub.recordedRequests().last())
    assertContains(sent, golden.greetingText)
    assertFalse("<%" in sent, "raw EJS leaked into stub host request: $sent")
    assertFalse("{{" in sent, "unexpanded macro leaked into stub host request: $sent")
  }

  @Test
  fun aSavedReplyKeepsWhatItsPromptWrote() = runBlocking {
    val chat = harness.chat(description = WRITTEN_BY_THE_PROMPT)

    replied(chat.id, "Hi.")
    replied(chat.id, "Again.")

    assertEquals(mapOf("turns" to "2"), variables.chat(chat.id))
    assertEquals(mapOf("weather" to "rain"), variables.global())
  }

  @Test
  fun ejsSetvarCommitsWithTheReplyAndNotBefore() = runBlocking {
    val chat = harness.chat(description = SET_BY_EJS)
    harness.gate.close()
    harness.sent(chat.id, "Hi.")
    promptSent(chat.id)

    assertEquals(emptyMap(), variables.chat(chat.id))
    harness.gate.open()
    harness.settled(chat.id)

    assertEquals(mapOf("mood" to "calm"), variables.chat(chat.id))
    assertEquals(mapOf("weather" to "rain"), variables.global())
  }

  @Test
  fun aFailedReplyLeavesWhatEjsSetUnwritten() = runBlocking {
    val chat = harness.chat("delay-3000", streaming = false, description = SET_BY_EJS)

    harness.sent(chat.id, "Hi.")
    assertIs<LiveReply.Failed>(harness.settled(chat.id))

    assertEquals(emptyMap(), variables.chat(chat.id))
    assertEquals(emptyMap(), variables.global())
  }

  @Test
  fun aFailedReplyLeavesTheVariablesAsTheyWere() = runBlocking {
    val chat = harness.chat("delay-3000", streaming = false, description = WRITTEN_BY_THE_PROMPT)

    harness.sent(chat.id, "{{setvar::mood::calm}}Hi.")
    assertIs<LiveReply.Failed>(harness.settled(chat.id))

    assertEquals(mapOf("mood" to "calm"), variables.chat(chat.id))
    assertEquals(emptyMap(), variables.global())
  }

  @Test
  fun repliesWrittenAtOnceInTwoChatsEachCountTheirGlobalIncrement() = runBlocking {
    val first = harness.chat(description = COUNTED_BY_THE_PROMPT)
    val second = harness.chat(description = COUNTED_BY_THE_PROMPT)
    harness.gate.close()
    harness.sent(first.id, "Hi.")
    harness.sent(second.id, "Hi.")
    promptSent(first.id)
    promptSent(second.id)

    harness.gate.open()
    harness.settled(first.id)
    harness.settled(second.id)

    assertEquals(mapOf("visits" to "2"), variables.global())
  }

  @Test
  fun aGlobalWrittenWhileAReplyStreamsIsWhatItsIncrementAddsTo() = runBlocking {
    val chat = harness.chat(description = COUNTED_BY_THE_PROMPT)
    harness.gate.close()
    harness.sent(chat.id, "Hi.")
    promptSent(chat.id)

    variables.write(chat.id, VariableWrites(global = mapOf("visits" to VariableWrite.Set("5"))))
    harness.gate.open()
    harness.settled(chat.id)

    assertEquals(mapOf("visits" to "6"), variables.global())
  }

  @Test
  fun aCompletedImpersonationKeepsWhatItsPromptWrote() = runBlocking {
    val chat = harness.chat(description = WRITTEN_BY_THE_PROMPT)

    harness.impersonations.impersonate(chat.id)
    assertEquals(null, assertIs<LiveImpersonation.Written>(harness.impersonated(chat.id)).cutOff)

    assertEquals(mapOf("turns" to "1"), variables.chat(chat.id))
    assertEquals(mapOf("weather" to "rain"), variables.global())
  }

  @Test
  fun aStoppedImpersonationLeavesTheVariablesAsTheyWere() = runBlocking {
    val chat = harness.chat(description = WRITTEN_BY_THE_PROMPT)
    harness.gate.close()
    harness.impersonations.impersonate(chat.id)
    promptSent(chat.id)

    harness.writer.stop(chat.id)

    assertEquals(UnfinishedWhy.Stopped, assertIs<LiveImpersonation.Written>(harness.impersonated(chat.id)).cutOff)
    assertEquals(emptyMap(), variables.chat(chat.id))
    assertEquals(emptyMap(), variables.global())
  }

  @Test
  fun aFailedImpersonationLeavesTheVariablesAsTheyWere() = runBlocking {
    val chat = harness.chat("delay-3000", streaming = false, description = WRITTEN_BY_THE_PROMPT)

    harness.impersonations.impersonate(chat.id)

    assertIs<LiveImpersonation.Failed>(harness.impersonated(chat.id))
    assertEquals(emptyMap(), variables.chat(chat.id))
    assertEquals(emptyMap(), variables.global())
  }

  private suspend fun promptSent(chatId: Uuid) = withTimeout(10.seconds) {
    harness.library.contextLogs.logs(chatId).first { it.isNotEmpty() }
  }

  @Test
  fun aStoppedReplyLeavesTheVariablesAsTheyWere() = runBlocking {
    val chat = harness.chat(description = WRITTEN_BY_THE_PROMPT)
    harness.gate.close()
    harness.sent(chat.id, "Hi.")

    harness.writer.stop(chat.id)
    harness.settled(chat.id)

    assertEquals(emptyMap(), variables.chat(chat.id))
    assertEquals(emptyMap(), variables.global())
  }
}
