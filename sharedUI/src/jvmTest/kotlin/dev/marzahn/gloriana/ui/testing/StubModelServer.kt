package dev.marzahn.gloriana.ui.testing

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private const val HTTP_OK = 200

class StubModelServer private constructor(private val server: HttpServer) : AutoCloseable {
  val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/v1"

  override fun close() = server.stop(0)

  companion object {
    fun start(
      status: AtomicInteger = AtomicInteger(HTTP_OK),
      replyText: String = "Hello back.",
      summaryText: String = "A brief summary.",
      summaryFinish: AtomicReference<String> = AtomicReference("stop"),
    ): StubModelServer {
      val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
      server.createContext("/v1/chat/completions") { exchange ->
        val body = exchange.requestBody.readBytes().decodeToString()
        val code = status.get()
        val isStream = "\"stream\":true" in body
        val (text, finish) = if ("Summarise" in body) summaryText to summaryFinish.get() else replyText to "stop"
        val response = when {
          code != HTTP_OK -> """{"error":{"message":"stub failure"}}"""
          isStream -> listOf(
            """data: {"choices":[{"delta":{"content":"$text"},"finish_reason":"$finish"}]}""",
            "data: [DONE]",
            "",
          ).joinToString("\n\n")
          else -> """{"choices":[{"message":{"role":"assistant","content":"$text"},"finish_reason":"$finish"}]}"""
        }
        val bytes = response.encodeToByteArray()
        val contentType = if (code == HTTP_OK && isStream) "text/event-stream" else "application/json"
        exchange.responseHeaders.add("Content-Type", contentType)
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
      }
      server.start()
      return StubModelServer(server)
    }
  }
}
