package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val TWO_SPEAKERS = "<START>\n{{user}}: Hi\n{{char}}: Hello"

private val exampleRows = listOf(WrapperPrompt.NewExampleChat.shippedDefault, "User: Hi", "Ada: Hello")

class ExampleMessagesContextLogTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private suspend fun newestLog(chatId: Uuid): ContextLog {
    val summary = harness.library.contextLogs.logs(chatId).first().first()
    return assertNotNull(harness.library.contextLogs.log(summary.id).first())
  }

  private fun loggedAndSent(format: ApiFormat) = runBlocking {
    val chat = harness.chat(exampleMessages = TWO_SPEAKERS) { it.copy(format = format) }
    harness.sent(chat.id)
    harness.settled(chat.id)
    val logged = newestLog(chat.id).sections
      .filter { it.origin == LogOrigin.Character(CharacterPart.ExampleMessages) }
      .map { it.text }
    logged to harness.stub.recordedRequests().last().getValue("body").jsonObject
  }

  @Test
  fun theContextLogShowsWhoSpeaksEachExampleTurnAsAnthropicSendsIt() {
    val (logged, body) = loggedAndSent(ApiFormat.AnthropicMessages)

    assertEquals(exampleRows, logged)
    val system = assertNotNull(body["system"] as? JsonPrimitive).content
    assertEquals(true, exampleRows.joinToString("\n\n") in system, system)
  }

  @Test
  fun theContextLogShowsWhoSpeaksEachExampleTurnSentByName() {
    val (logged, _) = loggedAndSent(ApiFormat.OpenAiChatCompletions)

    assertEquals(exampleRows, logged)
  }
}
