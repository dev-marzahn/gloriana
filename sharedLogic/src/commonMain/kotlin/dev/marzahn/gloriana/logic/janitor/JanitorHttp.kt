package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.connection.api.Scrubber
import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.json.parsedObject
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import kotlinx.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer

private const val CONNECT_TIMEOUT_MS = 15_000L
private const val SOCKET_TIMEOUT_MS = 30_000L
private const val REQUEST_TIMEOUT_MS = 45_000L
private const val ERROR_DETAIL_LIMIT = 400
private const val HTTP_OK_START = 200
private const val HTTP_OK_END = 299
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_SERVICE_UNAVAILABLE = 503
private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val GIF_MAGIC = "GIF8".encodeToByteArray()
private val RIFF_MAGIC = "RIFF".encodeToByteArray()
private val WEBP_MAGIC = "WEBP".encodeToByteArray()
private const val WEBP_MAGIC_OFFSET = 8

internal fun interface JanitorHttpClients {
  fun forUrl(url: Url): HttpClient
}

internal fun janitorHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
  expectSuccess = false
  followRedirects = false
  install(HttpTimeout) {
    connectTimeoutMillis = CONNECT_TIMEOUT_MS
    socketTimeoutMillis = SOCKET_TIMEOUT_MS
    requestTimeoutMillis = REQUEST_TIMEOUT_MS
  }
}

internal sealed interface JanitorHttpText {
  data class Ok(val status: Int, val body: String, val isHtml: Boolean) : JanitorHttpText

  data class Failed(val failure: JanitorFailure) : JanitorHttpText
}

internal sealed interface JanitorHttpBytes {
  data class Ok(val status: Int, val bytes: ByteArray) : JanitorHttpBytes

  data object NotImage : JanitorHttpBytes

  data class Failed(val failure: JanitorFailure) : JanitorHttpBytes
}

internal class JanitorHttp(
  private val clients: JanitorHttpClients,
  private val hosts: JanitorHosts,
) {
  suspend fun text(
    method: HttpMethod,
    url: Url,
    bearerToken: String? = null,
    jsonBody: String? = null,
  ): JanitorHttpText {
    val origins = hosts.resolveOrigins()
    if (!origins.isAllowedHost(url)) return JanitorHttpText.Failed(JanitorFailure.DisallowedHost)
    val sentToken = bearerToken?.takeIf { it.isNotBlank() && origins.isApiHost(url) }
    val response = send(method, url, sentToken, jsonBody)
    val body = response?.let { nullIfUnanswered { it.bodyAsText() } }
    return if (response == null || body == null) {
      JanitorHttpText.Failed(JanitorFailure.Offline)
    } else {
      classifyTextResponse(response.status.value, body, isHtmlResponse(response, body), sentToken)
    }
  }

  suspend fun <T : Any> getJson(
    url: Url,
    token: String?,
    serializer: KSerializer<T>,
  ): JanitorOutcome<T> = text(HttpMethod.Get, url, token).decodeJson(serializer)

  suspend fun <T : Any> postJson(
    url: Url,
    token: String,
    jsonBody: String,
    serializer: KSerializer<T>,
  ): JanitorOutcome<T> = text(HttpMethod.Post, url, token, jsonBody).decodeJson(serializer)

  suspend fun postUnit(
    url: Url,
    token: String,
    jsonBody: String,
  ): JanitorOutcome<Unit> = when (val resp = text(HttpMethod.Post, url, token, jsonBody)) {
    is JanitorHttpText.Failed -> JanitorOutcome.Failed(resp.failure)
    is JanitorHttpText.Ok -> if (resp.isHtml) {
      JanitorOutcome.Failed(JanitorFailure.Unreadable)
    } else {
      JanitorOutcome.Success(Unit)
    }
  }

  suspend fun getJsonObject(url: Url, token: String): JanitorOutcome<JsonObject> =
    when (val resp = text(HttpMethod.Get, url, token)) {
      is JanitorHttpText.Failed -> JanitorOutcome.Failed(resp.failure)
      is JanitorHttpText.Ok -> if (resp.isHtml) {
        JanitorOutcome.Failed(JanitorFailure.Unreadable)
      } else {
        val parsed = parsedObject(resp.body)
        if (parsed != null) JanitorOutcome.Success(parsed) else JanitorOutcome.Failed(JanitorFailure.Unreadable)
      }
    }

  suspend fun delete(url: Url, token: String): JanitorOutcome<Unit> =
    when (val resp = text(HttpMethod.Delete, url, token)) {
      is JanitorHttpText.Failed -> JanitorOutcome.Failed(resp.failure)
      is JanitorHttpText.Ok -> if (resp.isHtml) {
        JanitorOutcome.Failed(JanitorFailure.Unreadable)
      } else {
        JanitorOutcome.Success(Unit)
      }
    }

  suspend fun bytes(url: Url): JanitorHttpBytes {
    val origins = hosts.resolveOrigins()
    if (!origins.isAllowedHost(url)) return JanitorHttpBytes.Failed(JanitorFailure.DisallowedHost)
    val response = send(HttpMethod.Get, url, bearerToken = null, jsonBody = null)
    val payload = response?.let { nullIfUnanswered { it.bodyAsBytes() } }
    return when {
      response == null || payload == null -> JanitorHttpBytes.Failed(JanitorFailure.Offline)
      response.status.value in HTTP_OK_START..HTTP_OK_END ->
        if (isImageResponse(response, payload)) {
          JanitorHttpBytes.Ok(response.status.value, payload)
        } else {
          JanitorHttpBytes.NotImage
        }
      response.status.value == HTTP_UNAUTHORIZED -> JanitorHttpBytes.Failed(JanitorFailure.NeedsSignIn)
      else -> JanitorHttpBytes.Failed(JanitorFailure.HostError(response.status.value))
    }
  }

  private suspend fun send(
    method: HttpMethod,
    url: Url,
    bearerToken: String?,
    jsonBody: String?,
  ): HttpResponse? = nullIfUnanswered {
    clients.forUrl(url).request(url) {
      this.method = method
      if (bearerToken != null) {
        header(HttpHeaders.Authorization, "Bearer $bearerToken")
      }
      if (jsonBody != null) {
        contentType(ContentType.Application.Json)
        setBody(jsonBody)
      }
    }
  }

  private fun classifyTextResponse(
    status: Int,
    body: String,
    html: Boolean,
    sentToken: String?,
  ): JanitorHttpText = when {
    status in HTTP_OK_START..HTTP_OK_END -> JanitorHttpText.Ok(status, body, html)
    status == HTTP_UNAUTHORIZED -> JanitorHttpText.Failed(JanitorFailure.NeedsSignIn)
    (status == HTTP_FORBIDDEN || status == HTTP_SERVICE_UNAVAILABLE) && html ->
      JanitorHttpText.Failed(JanitorFailure.Unreadable)
    else -> {
      val scrubber = Scrubber(setOfNotNull(sentToken))
      val detail = scrubber.scrub(body).trim().take(ERROR_DETAIL_LIMIT)
      JanitorHttpText.Failed(JanitorFailure.HostError(status, detail))
    }
  }
}

internal suspend fun JanitorHttp.character(
  apiBase: Url,
  id: String,
  token: String?,
): JanitorOutcome<JanitorCharacterDto> =
  getJson(apiUrl(apiBase, "hampter", "characters", id), token, serializer<JanitorCharacterDto>())

internal fun apiUrl(apiBase: Url, vararg segments: String): Url =
  URLBuilder(apiBase).apply { appendPathSegments(*segments) }.build()

private fun <T : Any> JanitorHttpText.decodeJson(serializer: KSerializer<T>): JanitorOutcome<T> = when (this) {
  is JanitorHttpText.Failed -> JanitorOutcome.Failed(failure)
  is JanitorHttpText.Ok -> if (isHtml) {
    JanitorOutcome.Failed(JanitorFailure.Unreadable)
  } else {
    janitorJson.decodedOrNull(serializer, body)?.let { JanitorOutcome.Success(it) }
      ?: JanitorOutcome.Failed(JanitorFailure.Unreadable)
  }
}

private fun isHtmlResponse(response: HttpResponse, body: String): Boolean {
  val contentType = response.contentType()
  if (contentType != null && contentType.match(ContentType.Text.Html)) return true
  val trimmed = body.trimStart()
  return trimmed.startsWith("<!doctype html", ignoreCase = true) ||
    trimmed.startsWith("<html", ignoreCase = true)
}

private fun isImageResponse(response: HttpResponse, bytes: ByteArray): Boolean {
  val contentType = response.contentType()
  val isHtml = contentType != null && contentType.match(ContentType.Text.Html)
  return !isHtml && hasImageMagic(bytes)
}

private fun hasImageMagic(bytes: ByteArray): Boolean =
  matchesAt(bytes, 0, PNG_MAGIC) ||
    matchesAt(bytes, 0, JPEG_MAGIC) ||
    matchesAt(bytes, 0, GIF_MAGIC) ||
    (matchesAt(bytes, 0, RIFF_MAGIC) && matchesAt(bytes, WEBP_MAGIC_OFFSET, WEBP_MAGIC))

private fun matchesAt(bytes: ByteArray, offset: Int, expected: ByteArray): Boolean =
  bytes.size >= offset + expected.size && expected.indices.all { i -> bytes[offset + i] == expected[i] }

private suspend fun <T : Any> nullIfUnanswered(request: suspend () -> T): T? = failingAs(
  failed = { cause: Exception ->
    if (cause !is IOException) FallbackLog.record(cause)
    null
  },
  work = request,
)
