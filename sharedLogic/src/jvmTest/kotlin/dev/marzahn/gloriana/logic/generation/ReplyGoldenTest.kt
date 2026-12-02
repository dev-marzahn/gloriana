package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.api.TEST_KEY
import dev.marzahn.gloriana.logic.connection.api.json
import dev.marzahn.gloriana.logic.connection.api.recordedHeader
import dev.marzahn.gloriana.stubhost.PLAIN_REPLY
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val MAIN =
  "This is an ongoing story between Ada and User. Continue it with Ada's next reply, in character."
private const val DESCRIPTION = "Ada keeps a lighthouse."
private const val NEW_CHAT = "[The story starts here.]"
private const val GREETING = "Hello, User. I am Ada."
private const val SENT = "Hello, Ada."
private const val CONTINUE_NUDGE =
  "[Carry on from exactly where your last message stopped. Don't restate what it already says.]"
private const val IMPERSONATION =
  "[Write User's next message, in the voice and style User has used in this chat so far. " +
    "Write only what User says and does: no narrator, no system notes, and nothing for Ada.]"

class ReplyGoldenTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private fun requestFromAStoredChat(format: ApiFormat): JsonObject = runBlocking {
    val chat = harness.chat(format = format, description = "{{char}} keeps a lighthouse.")
    harness.sent(chat.id)
    harness.settled(chat.id)
    harness.stub.recordedRequests().single()
  }

  private fun requestAfterAReply(format: ApiFormat, next: suspend (chatId: Uuid, replyId: Uuid) -> Unit) =
    runBlocking {
      val chat = harness.chat(format = format, description = "{{char}} keeps a lighthouse.")
      val replyId = harness.sent(chat.id)
      harness.settled(chat.id)
      next(chat.id, replyId)
      harness.stub.recordedRequests().last().getValue("body")
    }

  private fun swipeRequest(format: ApiFormat) = requestAfterAReply(format) { chatId, replyId ->
    assertEquals(ReplyStartResult.Started(replyId), harness.writer.swipe(chatId, replyId))
    harness.settled(chatId)
  }

  private fun continueRequest(format: ApiFormat) = requestAfterAReply(format) { chatId, replyId ->
    assertEquals(ReplyStartResult.Started(replyId), harness.writer.continueMessage(chatId, replyId))
    harness.settled(chatId)
  }

  private fun impersonateRequest(format: ApiFormat) = requestAfterAReply(format) { chatId, _ ->
    assertEquals(ReplyStartResult.Impersonating, harness.impersonations.impersonate(chatId))
    harness.impersonated(chatId)
  }

  @Test
  fun aSwipeSendsTheHistoryBeforeTheSwipedMessageInEachFormat() {
    assertEquals(
      json(
        """
        {"model":"model-1","max_tokens":4096,"system":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "messages":[{"role":"user","content":"Let's get started."},
                     {"role":"assistant","content":"$GREETING"},
                     {"role":"user","content":"$SENT"}],
         "stream":true}
        """,
      ),
      swipeRequest(ApiFormat.AnthropicMessages),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"$MAIN"},
           {"role":"system","content":"$DESCRIPTION"},{"role":"system","content":"$NEW_CHAT"},
           {"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"}],
         "stream":true,"stream_options":{"include_usage":true}}
        """,
      ),
      swipeRequest(ApiFormat.OpenAiChatCompletions),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","instructions":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "input":[{"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"}],
         "store":false,"stream":true}
        """,
      ),
      swipeRequest(ApiFormat.OpenAiResponses),
    )
  }

  @Test
  fun aContinueSendsTheContinuedMessageAndTheContinueNudgeInEachFormat() {
    assertEquals(
      json(
        """
        {"model":"model-1","max_tokens":4096,"system":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "messages":[{"role":"user","content":"Let's get started."},
                     {"role":"assistant","content":"$GREETING"},
                     {"role":"user","content":"$SENT"},
                     {"role":"assistant","content":"$PLAIN_REPLY "},
                     {"role":"user","content":"$CONTINUE_NUDGE"}],
         "stream":true}
        """,
      ),
      continueRequest(ApiFormat.AnthropicMessages),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"$MAIN"},
           {"role":"system","content":"$DESCRIPTION"},{"role":"system","content":"$NEW_CHAT"},
           {"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"},
           {"role":"assistant","content":"$PLAIN_REPLY "},{"role":"system","content":"$CONTINUE_NUDGE"}],
         "stream":true,"stream_options":{"include_usage":true}}
        """,
      ),
      continueRequest(ApiFormat.OpenAiChatCompletions),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","instructions":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "input":[{"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"},
                  {"role":"assistant","content":"$PLAIN_REPLY "},{"role":"system","content":"$CONTINUE_NUDGE"}],
         "store":false,"stream":true}
        """,
      ),
      continueRequest(ApiFormat.OpenAiResponses),
    )
  }

  @Test
  fun aContinueJoinsWithThePresetsPostfixInTheStoredTextAndThePrefill() = runBlocking {
    val joins = listOf(null to " ", "" to "", " " to " ", "\n" to "\n", "\n\n" to "\n\n")

    val joined = joins.map { (postfix, _) ->
      val chat = harness.chat()
      val presetId = harness.library.presets.shippedWith(
        *listOfNotNull(postfix?.let { "continue_postfix" to JsonPrimitive(it) }).toTypedArray(),
      )
      val change = ChatSettingChange.Preset(presetId)
      assertEquals(ChatChangeResult.Changed, harness.library.repository.change(chat.id, change))
      val replyId = harness.sent(chat.id)
      harness.settled(chat.id)
      assertEquals(ReplyStartResult.Started(replyId), harness.writer.continueMessage(chat.id, replyId))
      harness.settled(chat.id)
      val sent = harness.stub.recordedRequests().last().getValue("body").jsonObject.getValue("messages").jsonArray
      val prefill = sent[sent.size - 2].jsonObject.getValue("content").jsonPrimitive.content
      prefill to harness.library.messages(chat.id).last().shown.text
    }

    assertEquals(
      joins.map { (_, join) -> PLAIN_REPLY + join to PLAIN_REPLY + join + PLAIN_REPLY },
      joined,
    )
  }

  @Test
  fun anImpersonateSendsTheWholeChatAndTheImpersonationPromptInEachFormat() {
    assertEquals(
      json(
        """
        {"model":"model-1","max_tokens":4096,"system":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "messages":[{"role":"user","content":"Let's get started."},
                     {"role":"assistant","content":"$GREETING"},
                     {"role":"user","content":"$SENT"},
                     {"role":"assistant","content":"$PLAIN_REPLY"},
                     {"role":"user","content":"$IMPERSONATION"}],
         "stream":true}
        """,
      ),
      impersonateRequest(ApiFormat.AnthropicMessages),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"$MAIN"},
           {"role":"system","content":"$DESCRIPTION"},{"role":"system","content":"$NEW_CHAT"},
           {"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"},
           {"role":"assistant","content":"$PLAIN_REPLY"},{"role":"system","content":"$IMPERSONATION"}],
         "stream":true,"stream_options":{"include_usage":true}}
        """,
      ),
      impersonateRequest(ApiFormat.OpenAiChatCompletions),
    )
    assertEquals(
      json(
        """
        {"model":"model-1","instructions":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "input":[{"role":"assistant","content":"$GREETING"},{"role":"user","content":"$SENT"},
                  {"role":"assistant","content":"$PLAIN_REPLY"},{"role":"system","content":"$IMPERSONATION"}],
         "store":false,"stream":true}
        """,
      ),
      impersonateRequest(ApiFormat.OpenAiResponses),
    )
  }

  @Test
  fun anthropicMessages() {
    val request = requestFromAStoredChat(ApiFormat.AnthropicMessages)

    assertEquals(TEST_KEY, request.recordedHeader("x-api-key"))
    assertEquals(
      json(
        """
        {"model":"model-1","max_tokens":4096,"system":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "messages":[{"role":"user","content":"Let's get started."},
                     {"role":"assistant","content":"Hello, User. I am Ada."},
                     {"role":"user","content":"Hello, Ada."}],
         "stream":true}
        """,
      ),
      request["body"],
    )
  }

  @Test
  fun openAiChatCompletions() {
    val request = requestFromAStoredChat(ApiFormat.OpenAiChatCompletions)

    assertEquals("Bearer $TEST_KEY", request.recordedHeader("authorization"))
    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"$MAIN"},
           {"role":"system","content":"$DESCRIPTION"},{"role":"system","content":"$NEW_CHAT"},
           {"role":"assistant","content":"Hello, User. I am Ada."},{"role":"user","content":"Hello, Ada."}],
         "stream":true,"stream_options":{"include_usage":true}}
        """,
      ),
      request["body"],
    )
  }

  @Test
  fun macrosInTheCardAndTheMessageAreExpandedInTheRequest() {
    val request = runBlocking {
      val chat = harness.chat(description = "{{char}} keeps a lighthouse on {{weekday}}.{{// note}} {{roll::2d1+1}}")
      harness.sent(chat.id, "Hello, {{CHAR}}{{noop}}, at {{time}} on {{date}}.")
      harness.settled(chat.id)
      harness.stub.recordedRequests().single()
    }

    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"$MAIN"},
           {"role":"system","content":"Ada keeps a lighthouse on Tuesday. 3"},{"role":"system","content":"$NEW_CHAT"},
           {"role":"assistant","content":"Hello, User. I am Ada."},
           {"role":"user","content":"Hello, Ada, at 2:07 PM on March 5, 2024."}],
         "stream":true,"stream_options":{"include_usage":true}}
        """,
      ),
      request["body"],
    )
  }

  @Test
  fun openAiResponses() {
    val request = requestFromAStoredChat(ApiFormat.OpenAiResponses)

    assertEquals("Bearer $TEST_KEY", request.recordedHeader("authorization"))
    assertEquals(
      json(
        """
        {"model":"model-1","instructions":"$MAIN\n\n$DESCRIPTION\n\n$NEW_CHAT",
         "input":[{"role":"assistant","content":"Hello, User. I am Ada."},{"role":"user","content":"Hello, Ada."}],
         "store":false,"stream":true}
        """,
      ),
      request["body"],
    )
  }
}
