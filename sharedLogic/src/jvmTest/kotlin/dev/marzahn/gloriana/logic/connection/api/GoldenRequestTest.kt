package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.connection.StreamValue
import dev.marzahn.gloriana.logic.connection.streamValue
import dev.marzahn.gloriana.logic.roles.PromptRole
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GoldenRequestTest {
  private val sections = listOf(
    TextSection(PromptRole.System, "You are Wren."),
    TextSection(PromptRole.System, "Scene: a library."),
    TextSection(PromptRole.User, "Hello"),
    TextSection(PromptRole.Assistant, "Hi."),
    TextSection(PromptRole.System, "Keep it short."),
    TextSection(PromptRole.User, "Tell me more"),
  )
  private val global = Samplers(temperature = 0.3, topP = 0.9)

  private fun golden(fields: ConnectionFields) = fields.copy(
    samplers = Samplers(temperature = 0.7),
    customBody = json("""{"metadata":{"user":"u1"}}"""),
    timeoutSeconds = 30,
  )

  private fun request(
    format: ApiFormat,
    key: String? = "sk-1",
    headers: List<HostHeader> = emptyList(),
    sections: List<PromptSection> = this.sections,
    fields: (ConnectionFields) -> ConnectionFields = ::golden,
  ): HostRequest {
    val connection = openedConnection(format, key = key, headers = headers, fields = fields)
    val adapter = format.adapter
    val body = adapter.body(sections, connection.fields, mergeSamplers(format, global, connection.fields.samplers))
    return checkNotNull(hostRequest(connection, HttpMethod.Post, adapter.path, body))
  }

  private fun HostRequest.headerList() = headers.map { it.name.canonical to it.value }

  @Test
  fun anthropicMessages() {
    val request = request(ApiFormat.AnthropicMessages)

    assertEquals("https://host.example/v1/messages", request.url.toString())
    assertEquals(listOf("anthropic-version" to "2023-06-01", "x-api-key" to "sk-1"), request.headerList())
    assertEquals(30, request.timeoutSeconds)
    assertEquals(
      json(
        """
        {"model":"model-1","max_tokens":4096,"system":"You are Wren.\n\nScene: a library.",
         "messages":[{"role":"user","content":"Hello"},{"role":"assistant","content":"Hi."},
                     {"role":"user","content":"Keep it short.\n\nTell me more"}],
         "stream":true,"temperature":0.7,"top_p":0.9,"metadata":{"user":"u1"}}
        """,
      ),
      request.body,
    )
  }

  @Test
  fun openAiChatCompletions() {
    val request = request(ApiFormat.OpenAiChatCompletions)

    assertEquals("https://host.example/v1/chat/completions", request.url.toString())
    assertEquals(listOf("authorization" to "Bearer sk-1"), request.headerList())
    assertEquals(
      json(
        """
        {"model":"model-1","messages":[{"role":"system","content":"You are Wren."},
          {"role":"system","content":"Scene: a library."},{"role":"user","content":"Hello"},
          {"role":"assistant","content":"Hi."},{"role":"system","content":"Keep it short."},
          {"role":"user","content":"Tell me more"}],
         "stream":true,"temperature":0.7,"top_p":0.9,"stream_options":{"include_usage":true},
         "metadata":{"user":"u1"}}
        """,
      ),
      request.body,
    )
  }

  @Test
  fun openAiResponses() {
    val request = request(ApiFormat.OpenAiResponses)

    assertEquals("https://host.example/v1/responses", request.url.toString())
    assertEquals(listOf("authorization" to "Bearer sk-1"), request.headerList())
    assertEquals(
      json(
        """
        {"model":"model-1","instructions":"You are Wren.\n\nScene: a library.",
         "input":[{"role":"user","content":"Hello"},{"role":"assistant","content":"Hi."},
                  {"role":"system","content":"Keep it short."},{"role":"user","content":"Tell me more"}],
         "store":false,"stream":true,"temperature":0.7,"top_p":0.9,"metadata":{"user":"u1"}}
        """,
      ),
      request.body,
    )
  }

  @Test
  fun aReplyLengthInTheCustomBodyIsSentInEveryFormat() {
    val lengthKeys = mapOf(
      ApiFormat.AnthropicMessages to "max_tokens",
      ApiFormat.OpenAiChatCompletions to "max_completion_tokens",
      ApiFormat.OpenAiResponses to "max_output_tokens",
    )

    lengthKeys.forEach { (format, key) ->
      val body = request(format) { it.copy(customBody = json("""{"$key":300}""")) }.body

      assertEquals(JsonPrimitive(300), body?.get(key), "$format")
    }
  }

  @Test
  fun anthropicAsksForTheReplyReserveSoPromptAndReplyFitTheHostsContext() {
    val body = request(ApiFormat.AnthropicMessages) {
      golden(it).copy(hostContextTokens = 8_192)
    }.body

    assertEquals(JsonPrimitive(2_048), body?.get("max_tokens"))
  }

  @Test
  fun onlyAnthropicMessagesAsksForAReplyLength() {
    val lengthKeys = setOf("max_tokens", "max_completion_tokens", "max_output_tokens")

    val sent = ApiFormat.entries.associateWith { format ->
      request(format).body?.keys.orEmpty().intersect(lengthKeys)
    }

    assertEquals(
      mapOf(
        ApiFormat.AnthropicMessages to setOf("max_tokens"),
        ApiFormat.OpenAiChatCompletions to emptySet(),
        ApiFormat.OpenAiResponses to emptySet(),
      ),
      sent,
    )
  }

  @Test
  fun anthropicSendsAUserTurnWhenThePromptHoldsOnlySystemText() {
    val systemOnly = listOf(TextSection(PromptRole.System, "You are Wren."))

    val body = request(ApiFormat.AnthropicMessages, sections = systemOnly).body

    assertEquals(json("""{"m":[{"role":"user","content":"$OPENING_USER_TURN"}]}""")["m"], body?.get("messages"))
  }

  @Test
  fun exampleTurnsGoNamedInChatCompletionsAndPrefixedWithTheSpeakerElsewhere() {
    val examples = listOf(
      ExampleTurnSection(ExampleSpeaker(ExampleSide.User, "Sam"), "Hi"),
      ExampleTurnSection(ExampleSpeaker(ExampleSide.Character, "Ada"), "Ada: Hello"),
      TextSection(PromptRole.User, "Go on"),
    )

    val sent = ApiFormat.entries.associateWith { request(it, sections = examples).body }

    assertEquals(
      json(
        """
        {"m":[{"role":"system","content":"Hi","name":"example_user"},
              {"role":"system","content":"Ada: Hello","name":"example_assistant"},
              {"role":"user","content":"Go on"}]}
        """,
      )["m"],
      sent.getValue(ApiFormat.OpenAiChatCompletions)?.get("messages"),
    )
    assertEquals(JsonPrimitive("Sam: Hi\n\nAda: Hello"), sent.getValue(ApiFormat.AnthropicMessages)?.get("system"))
    assertEquals(JsonPrimitive("Sam: Hi\n\nAda: Hello"), sent.getValue(ApiFormat.OpenAiResponses)?.get("instructions"))
  }

  @Test
  fun aConnectionWithNoKeySendsNoKeyHeader() {
    ApiFormat.entries.forEach { format ->
      val names = request(format, key = null).headers.map { it.name.canonical }
      assertEquals(listOfNotNull("anthropic-version".takeIf { format == ApiFormat.AnthropicMessages }), names)
    }
  }

  @Test
  fun customHeadersComeAfterTheAdaptersOwnAndReplaceOneOfTheSameName() {
    val custom = listOf(header("X-API-KEY", "host-key"), header("X-Org", "o1"))

    val request = request(ApiFormat.AnthropicMessages, headers = custom)

    assertEquals(
      listOf("anthropic-version" to "2023-06-01", "x-api-key" to "host-key", "x-org" to "o1"),
      request.headerList(),
    )
  }

  @Test
  fun streamingOffSendsStreamFalseAndNoStreamOptions() {
    val body = request(ApiFormat.OpenAiChatCompletions) { golden(it).copy(streaming = false) }.body

    assertEquals(StreamValue.Off, body?.streamValue())
    assertNull(body?.get("stream_options"))
  }

  @Test
  fun aCustomBodyThatTurnsStreamingOffDropsStreamOptions() {
    val custom = json("""{"stream":false}""")

    val body = request(ApiFormat.OpenAiChatCompletions) { golden(it).copy(customBody = custom) }.body

    assertEquals(StreamValue.Off, body?.streamValue())
    assertNull(body?.get("stream_options"))
  }

  @Test
  fun theCustomBodyCanTurnStoreOnAndDropIncludeUsage() {
    val custom = json("""{"store":true,"stream_options":{"include_usage":null}}""")

    val stored = request(ApiFormat.OpenAiResponses) { golden(it).copy(customBody = custom) }.body
    val noUsage = request(ApiFormat.OpenAiChatCompletions) { golden(it).copy(customBody = custom) }.body

    assertEquals("true", stored?.get("store").toString())
    assertEquals("{}", noUsage?.get("stream_options").toString())
  }
}
