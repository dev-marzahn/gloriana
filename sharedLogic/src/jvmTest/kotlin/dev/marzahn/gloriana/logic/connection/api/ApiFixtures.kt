package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.keys.HeaderName
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.OpenResult
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.keys.SecretSlot
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.stubhost.RunningStubHost
import dev.marzahn.gloriana.stubhost.startStubHost
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal const val TEST_KEY = "sk-stub/MARKER-1"

internal val greeting = listOf(
  TextSection(PromptRole.System, "You are Wren."),
  TextSection(PromptRole.User, "Hello"),
)

internal fun header(name: String, value: String) = HostHeader(HeaderName.of(name), value)

internal fun openedConnection(
  format: ApiFormat,
  baseUrl: String = "https://host.example/v1",
  key: String? = TEST_KEY,
  headers: List<HostHeader> = emptyList(),
  fields: (ConnectionFields) -> ConnectionFields = { it },
) = OpenedConnection(fields(ConnectionFields("Stub", format, baseUrl, "model-1")), key, headers)

internal fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

internal class AnsweringVault(vault: KeyVault, private val answer: OpenResult) : KeyVault by vault {
  override suspend fun open(slot: SecretSlot, secret: SealedSecret): OpenResult = answer
}

internal class ThrowingVault(vault: KeyVault) : KeyVault by vault {
  override suspend fun open(slot: SecretSlot, secret: SealedSecret): OpenResult = error("a bug in the vault")
}

internal class StubHostReplies(
  directory: Path,
  delay: Duration = 3.seconds,
  private val oneTimeoutSecond: Duration = 1.seconds,
) : AutoCloseable {
  val host: RunningStubHost = runBlocking { startStubHost(directory.resolve("record.jsonl"), delay = delay) }
  val calls = HostCalls(OkHttpModelClients(OpenLocalNetwork, Dns.SYSTEM), OpenLocalNetwork, oneTimeoutSecond)
  val replies = ModelReplies(calls)

  fun connection(
    format: ApiFormat,
    mode: String,
    key: String? = TEST_KEY,
    headers: List<HostHeader> = emptyList(),
    fields: (ConnectionFields) -> ConnectionFields = { it },
  ) = openedConnection(format, host.baseUrl(mode), key, headers, fields)

  fun events(connection: OpenedConnection, global: Samplers = Samplers()): List<ModelEvent> =
    runBlocking { replies.reply(greeting, connection, global).toList() }

  fun eventsThrough(
    interceptor: Interceptor,
    connection: OpenedConnection,
    onEvent: (ModelEvent) -> Unit = {},
  ): List<ModelEvent> {
    val engine = OkHttp.create {
      allowOnlyPrivateHosts(OpenLocalNetwork, LocalNamesChecked(OpenLocalNetwork, Dns.SYSTEM))
      addInterceptor(interceptor)
    }
    return modelHttpClient(engine).use { client ->
      val intercepted = ModelReplies(HostCalls({ client }, OpenLocalNetwork, oneTimeoutSecond))
      runBlocking {
        withTimeout(1.minutes) {
          intercepted.reply(greeting, connection, Samplers()).onEach { onEvent(it) }.toList()
        }
      }
    }
  }

  fun recordedRequests(): List<JsonObject> = runBlocking { host.recorded() }
    .lines().filter(String::isNotBlank).map(::json)

  override fun close() = host.close()
}

private fun Interceptor.Chain.proceedWithoutSocketTimeouts(): Response =
  withConnectTimeout(0, TimeUnit.MILLISECONDS)
    .withReadTimeout(0, TimeUnit.MILLISECONDS)
    .withWriteTimeout(0, TimeUnit.MILLISECONDS)
    .proceed(request())

internal val withoutSocketTimeouts = Interceptor { chain -> chain.proceedWithoutSocketTimeouts() }

internal class ReadTimeoutAfterFirstText(firstText: String) : Interceptor {
  private val firstTextEvent = Regex("${Regex.escape(firstText)}.*\n\n")
  private val textReceived = CountDownLatch(1)

  fun received(event: ModelEvent) {
    if (event is ModelEvent.TextDelta) textReceived.countDown()
  }

  override fun intercept(chain: Interceptor.Chain): Response {
    val readTimeoutMillis = chain.readTimeoutMillis()
    check(readTimeoutMillis > 0) { "the app set no read timeout" }
    val response = chain.proceedWithoutSocketTimeouts()
    val body = response.body
    val source = TimedAfterFirstText(body.source(), readTimeoutMillis.toLong()).buffer()
    return response.newBuilder().body(source.asResponseBody(body.contentType(), body.contentLength())).build()
  }

  private inner class TimedAfterFirstText(host: Source, private val readTimeoutMillis: Long) : ForwardingSource(host) {
    private val arrived = Buffer()

    override fun read(sink: Buffer, byteCount: Long): Long {
      if (firstTextEvent.containsMatchIn(arrived.snapshot().utf8())) {
        textReceived.await(1, TimeUnit.MINUTES)
        timeout().timeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
      }
      val sizeBefore = sink.size
      return super.read(sink, byteCount).also { read -> if (read > 0) sink.copyTo(arrived, sizeBefore, read) }
    }
  }
}

internal fun JsonObject.recordedHeader(name: String): String? =
  getValue("headers").jsonObject[name]?.jsonArray?.single()?.jsonPrimitive?.content

internal fun List<ModelEvent>.text(): String = filterIsInstance<ModelEvent.TextDelta>().joinToString("") { it.text }

internal fun List<ModelEvent>.reasoning(): String =
  filterIsInstance<ModelEvent.ReasoningDelta>().joinToString("") { it.text }

internal fun List<ModelEvent>.failure(): ModelApiError? = (lastOrNull() as? ModelEvent.Failed)?.error

internal val everyWay: List<Pair<ApiFormat, Boolean>> =
  ApiFormat.entries.flatMap { format -> listOf(format to true, format to false) }

internal fun streaming(on: Boolean): (ConnectionFields) -> ConnectionFields = { it.copy(streaming = on) }
