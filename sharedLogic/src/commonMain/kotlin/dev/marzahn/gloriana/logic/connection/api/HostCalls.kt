package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ContentTypeHeader
import dev.marzahn.gloriana.logic.connection.contentTypeOrNull
import dev.marzahn.gloriana.logic.connection.headerFaults
import dev.marzahn.gloriana.logic.files.readAtMost
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.io.IOException
import kotlinx.io.readString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal const val WHOLE_REPLY_MAX_BYTES = 16L * 1024 * 1024

internal class PlainHttpRefused : IOException()

internal class LocalNetworkRefused : IOException()

internal fun interface ModelHttpClients {
  fun forUrl(url: Url): HttpClient
}

internal fun modelHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
  expectSuccess = false
  followRedirects = false
  install(HttpTimeout)
}

internal sealed interface HostReply {
  val error: ModelApiError?

  class Body(val text: String) : HostReply {
    override val error: ModelApiError? get() = null
  }

  class Failed(override val error: ModelApiError) : HostReply
}

internal sealed interface HostEvent {
  class Data(val text: String) : HostEvent

  class Failed(val error: ModelApiError) : HostEvent
}

internal class HostCalls(
  private val clients: ModelHttpClients,
  private val localNetwork: LocalNetworkAccess,
  private val oneTimeoutSecond: Duration = 1.seconds,
) {
  suspend fun whole(request: HostRequest): HostReply {
    refusal(request)?.let { return HostReply.Failed(it) }
    val first = wholeOnce(request)
    return if (allowedAfterDenial(first.error)) wholeOnce(request) else first
  }

  fun events(request: HostRequest): Flow<HostEvent> = channelFlow {
    val sending: suspend (String) -> Unit = { data -> send(HostEvent.Data(data)) }
    val failure = refusal(request) ?: eventsOnce(request, sending).let { first ->
      if (allowedAfterDenial(first)) eventsOnce(request, sending) else first
    }
    failure?.let { send(HostEvent.Failed(it)) }
  }

  private suspend fun allowedAfterDenial(error: ModelApiError?): Boolean =
    error == ModelApiError.LocalNetworkDenied && localNetwork.request()

  private suspend fun wholeOnce(request: HostRequest): HostReply =
    failingOnTheNetworkAs({ HostReply.Failed(failureOf(it)) }) {
      answerTo(request) { response ->
        if (response.status.isSuccess()) {
          wholeReply(response, request.scrubber)
        } else {
          HostReply.Failed(statusError(response, request.scrubber))
        }
      }
    }

  private suspend fun eventsOnce(request: HostRequest, onData: suspend (String) -> Unit): ModelApiError? {
    val scrubber = request.scrubber
    return failingOnTheNetworkAs(::failureOf) {
      answerTo(request, asking = { accept(ContentType.Text.EventStream) }) { response ->
        when {
          !response.status.isSuccess() -> statusError(response, scrubber)
          !response.isEventStream() ->
            ModelApiError.HostError(response.status.value, scrubber.errorBody(response.bodyAsChannel()))
          else -> {
            response.bodyAsChannel().readEventData { data -> if (data.isNotBlank()) onData(data) }
            null
          }
        }
      }
    }
  }

  private suspend fun <T> answerTo(
    request: HostRequest,
    asking: HttpRequestBuilder.() -> Unit = {},
    read: suspend (HttpResponse) -> T,
  ): T = clients.forUrl(request.url).prepareRequest {
    applyTo(request, oneTimeoutSecond)
    asking()
  }.execute(read)
}

private fun refusal(request: HostRequest): ModelApiError? = ModelApiError.BadHeader.takeIf {
  request.headers.any { header -> headerFaults(header.name.canonical, header.value).isNotEmpty() }
}

private suspend fun wholeReply(response: HttpResponse, scrubber: Scrubber): HostReply {
  val body = response.bodyAsChannel().readAtMost(WHOLE_REPLY_MAX_BYTES + 1)
  val tooLong = body.size > WHOLE_REPLY_MAX_BYTES
  val text = body.readString()
  return if (tooLong) HostReply.Failed(scrubber.errorSaidIn(text)) else HostReply.Body(text)
}

private fun HttpResponse.isEventStream(): Boolean =
  headers[HttpHeaders.ContentType]?.let(::contentTypeOrNull)?.match(ContentType.Text.EventStream) == true

private suspend fun statusError(response: HttpResponse, scrubber: Scrubber): ModelApiError =
  statusError(
    response.status,
    scrubber.errorBody(response.bodyAsChannel()),
    response.headers[HttpHeaders.RetryAfter],
  )

private fun HttpRequestBuilder.applyTo(request: HostRequest, oneTimeoutSecond: Duration) {
  method = request.method
  url.takeFrom(request.url)
  request.headers.filterNot { it.name == ContentTypeHeader }.forEach { headers.append(it.name.canonical, it.value) }
  val waitMillis = (oneTimeoutSecond * request.timeoutSeconds).inWholeMilliseconds
  timeout {
    connectTimeoutMillis = waitMillis
    socketTimeoutMillis = waitMillis
    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
  }
  request.body?.let { body ->
    val type = request.headers.lastOrNull { it.name == ContentTypeHeader }?.value?.let(::contentTypeOrNull)
    setBody(TextContent(body.toString(), type ?: ContentType.Application.Json))
  }
}

private inline fun <T> failingOnTheNetworkAs(failed: (IOException) -> T, work: () -> T): T = try {
  work()
} catch (failure: IOException) {
  failed(failure)
}

private fun failureOf(failure: IOException): ModelApiError =
  generateSequence<Throwable>(failure) { it.cause }.firstNotNullOfOrNull { cause ->
    when (cause) {
      is PlainHttpRefused -> ModelApiError.PlainHttpToPublicHost
      is LocalNetworkRefused -> ModelApiError.LocalNetworkDenied
      is ConnectTimeoutException, is SocketTimeoutException -> ModelApiError.Timeout
      else -> null
    }
  } ?: ModelApiError.Unreachable
