package dev.marzahn.gloriana.stubhost

import io.ktor.http.Headers

internal sealed interface ApiFormat {
  val path: String
  val keyHeader: String
  val fixedHeaders: Set<String> get() = emptySet()

  fun key(headers: Headers): String?

  fun whole(reply: Reply, request: ModelRequest): String

  fun stream(reply: Reply, request: ModelRequest): List<SseEvent>

  fun unfinishedStream(reply: Reply, request: ModelRequest): List<SseEvent>

  fun streamError(failure: Failure, request: ModelRequest, sent: Int): SseEvent

  fun error(failure: Failure): String

  fun modelList(models: List<StubModel>): String

  companion object {
    val all: List<ApiFormat> by lazy { listOf(AnthropicMessages, ChatCompletions, OpenAiResponses) }
    val byPath: Map<String, ApiFormat> by lazy { all.associateBy(ApiFormat::path) }
  }
}
