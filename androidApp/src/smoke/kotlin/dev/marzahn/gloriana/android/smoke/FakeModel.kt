package dev.marzahn.gloriana.android.smoke

import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import java.net.HttpURLConnection

internal const val FAKE_MODEL_ID = "practice-model"

private const val REPLY = "The lamp is steady and the kettle is warm. We can wait out the storm here."
private const val PAUSE_BEFORE_EACH_PART_MILLIS = 150L
private const val MODEL_LIST_PATH = "/models"
private const val MODEL_LIST = """{"object":"list","data":[{"id":"$FAKE_MODEL_ID"}]}"""

private val replyEvents: List<String> =
  REPLY.split(Regex("(?<= )")).map { part ->
    event("""{"choices":[{"index":0,"delta":{"content":${JsonPrimitive(part)}},"finish_reason":null}]}""")
  } + event("""{"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""") + event("[DONE]")

private fun event(data: String): String = "data: $data\n\n"

internal object FakeModel : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    return if (request.url.encodedPath.endsWith(MODEL_LIST_PATH)) {
      answer(request, "application/json", MODEL_LIST.toResponseBody())
    } else {
      answer(request, "text/event-stream", PartByPart(replyEvents).buffer().asResponseBody())
    }
  }

  private fun answer(request: Request, contentType: String, body: ResponseBody): Response = Response.Builder()
    .request(request)
    .protocol(Protocol.HTTP_1_1)
    .code(HttpURLConnection.HTTP_OK)
    .message("OK")
    .header("Content-Type", contentType)
    .body(body)
    .build()
}

private class PartByPart(parts: List<String>) : Source {
  private val waiting = ArrayDeque(parts)
  private val arrived = Buffer()

  override fun read(sink: Buffer, byteCount: Long): Long {
    if (arrived.exhausted()) {
      val part = waiting.removeFirstOrNull() ?: return -1
      Thread.sleep(PAUSE_BEFORE_EACH_PART_MILLIS)
      arrived.writeUtf8(part)
    }
    return arrived.read(sink, byteCount)
  }

  override fun timeout(): Timeout = Timeout.NONE

  override fun close() = waiting.clear()
}
