package dev.marzahn.gloriana.logic.janitor

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

internal data class RecordedJanitorRequest(
  val method: String,
  val path: String,
  val query: String?,
  val authorization: String?,
  val body: String,
)

internal data class StubResponse(
  val status: Int,
  val contentType: String = "application/json",
  val body: ByteArray = ByteArray(0),
) {
  companion object {
    fun json(body: String, status: Int = 200) = StubResponse(status, "application/json", body.encodeToByteArray())

    fun html(body: String, status: Int = 403) =
      StubResponse(status, "text/html; charset=utf-8", body.encodeToByteArray())

    fun bytes(bytes: ByteArray, contentType: String = "image/png", status: Int = 200) =
      StubResponse(status, contentType, bytes)
  }
}

internal class JanitorStubServer(
  private val handler: (RecordedJanitorRequest) -> StubResponse,
) : AutoCloseable {
  private val executor = Executors.newCachedThreadPool()
  private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
  val recorded = CopyOnWriteArrayList<RecordedJanitorRequest>()

  val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

  init {
    server.executor = executor
    server.createContext("/") { exchange -> handle(exchange) }
    server.start()
  }

  private fun handle(exchange: HttpExchange) {
    val body = exchange.requestBody.readAllBytes().decodeToString()
    val req = RecordedJanitorRequest(
      method = exchange.requestMethod,
      path = exchange.requestURI.path,
      query = exchange.requestURI.rawQuery,
      authorization = exchange.requestHeaders.getFirst("Authorization"),
      body = body,
    )
    recorded.add(req)
    val resp = handler(req)
    exchange.responseHeaders.set("Content-Type", resp.contentType)
    exchange.sendResponseHeaders(resp.status, resp.body.size.toLong())
    exchange.responseBody.use { it.write(resp.body) }
  }

  override fun close() {
    server.stop(0)
    executor.shutdownNow()
  }
}
