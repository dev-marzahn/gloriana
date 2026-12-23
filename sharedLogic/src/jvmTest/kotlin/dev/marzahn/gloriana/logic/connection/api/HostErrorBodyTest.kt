package dev.marzahn.gloriana.logic.connection.api

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.MASK
import dev.marzahn.gloriana.logic.connection.Samplers
import io.ktor.http.HttpMethod
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.close
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import org.junit.jupiter.api.AfterEach
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val TENANT = "X-Tenant"
private const val JSON = "application/json"
private const val EVENTS = "text/event-stream"
private const val CAP = 8 * 1024
private const val SENT_BEFORE_THE_HOST_HOLDS = 64 * 1024
private const val TEN_MEGABYTES = 10L * 1024 * 1024
private val LONG_TENANT = "acme-tenant".padEnd(1_500, '7')

class HostErrorBodyTest {
  private val released = CountDownLatch(1)
  private val threads = Executors.newCachedThreadPool()
  private var answer: (HttpExchange) -> Unit = {}
  private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
    executor = threads
    createContext("/") { exchange -> answer(exchange) }
    start()
  }
  private val calls = HostCalls(OkHttpModelClients(OpenLocalNetwork, Dns.SYSTEM), OpenLocalNetwork)

  @AfterEach
  fun stop() {
    released.countDown()
    server.stop(0)
    threads.shutdownNow()
  }

  private fun hostAnswers(status: Int, type: String, body: (tenant: String) -> String) {
    answer = { exchange ->
      val bytes = body(exchange.requestHeaders.getFirst(TENANT)).encodeToByteArray()
      exchange.responseHeaders.add("Content-Type", type)
      exchange.sendResponseHeaders(status, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
  }

  private fun hostHoldsATenMegabyteBodyAfterItsStart(status: Int, start: String) {
    answer = { exchange ->
      exchange.responseHeaders.add("Content-Type", "text/plain")
      exchange.sendResponseHeaders(status, TEN_MEGABYTES)
      exchange.responseBody.write(start.padEnd(SENT_BEFORE_THE_HOST_HOLDS, '.').encodeToByteArray())
      exchange.responseBody.flush()
      released.await()
    }
  }

  private fun hostDropsTheConnectionAfter(status: Int, start: (tenant: String) -> String) {
    answer = { exchange ->
      exchange.responseHeaders.add("Content-Type", "text/plain")
      exchange.sendResponseHeaders(status, TEN_MEGABYTES)
      exchange.responseBody.write(start(exchange.requestHeaders.getFirst(TENANT)).encodeToByteArray())
      exchange.responseBody.flush()
      exchange.close()
    }
  }

  private fun connection(tenant: String, streams: Boolean) = openedConnection(
    ApiFormat.OpenAiChatCompletions,
    baseUrl = "http://127.0.0.1:${server.address.port}/v1",
    headers = listOf(header(TENANT, tenant)),
    fields = { it.copy(streaming = streams, timeoutSeconds = 2) },
  )

  private fun reply(tenant: String, streams: Boolean): List<ModelEvent> = runBlocking {
    ModelReplies(calls).reply(greeting, connection(tenant, streams), Samplers()).toList()
  }

  private fun modelList(tenant: String): ProbeResult<List<HostModel>> = runBlocking {
    val request = checkNotNull(hostRequest(connection(tenant, streams = false), HttpMethod.Get, "models", body = null))
    when (val reply = calls.whole(request)) {
      is HostReply.Body -> modelListOf(reply.text, request.scrubber)
      is HostReply.Failed -> ProbeResult.Failed(reply.error)
    }
  }

  @Test
  fun aCustomHeadersValueTheHostEchoesIsMaskedOnEveryPathToAnError() {
    val echo = { tenant: String -> """{"error":{"message":"no tenant $tenant here"}}""" }
    listOf("acme-tenant-7", "acme").forEach { tenant ->
      hostAnswers(500, JSON, echo)
      val statusOfAWholeReply = reply(tenant, streams = false).failure()
      val statusOfAStream = reply(tenant, streams = true).failure()
      hostAnswers(200, JSON, echo)
      val noEventStream = reply(tenant, streams = true).failure()
      val noReply = reply(tenant, streams = false).failure()
      val noModelList = assertIs<ProbeResult.Failed>(modelList(tenant)).error
      hostAnswers(200, EVENTS) { "data: ${echo(it)}\n\n" }
      val insideTheStream = reply(tenant, streams = true).failure()

      listOf(statusOfAWholeReply, statusOfAStream, noEventStream, noReply, noModelList, insideTheStream).forEach {
        val error = assertIs<ModelApiError.WithBody>(it)
        assertEquals("""{"error":{"message":"no tenant $MASK here"}}""", error.body)
        assertEquals("no tenant $MASK here", error.hostMessage)
      }
    }
  }

  @Test
  fun aTenMegabyteErrorIsCutWithoutReadingItWholeAndASecretAcrossTheCutShowsNoPart() {
    listOf(TEST_KEY, "acme-tenant-7", "acme").forEach { secret ->
      listOf(500, 200).forEach { status ->
        listOf(true, false).filter { streams -> streams || status == 500 }.forEach { streams ->
          val beforeTheSecret = ".".repeat(CAP - 2)
          hostHoldsATenMegabyteBodyAfterItsStart(status, beforeTheSecret + secret)

          val tenant = secret.takeUnless { it == TEST_KEY } ?: "other"
          val error = assertIs<ModelApiError.HostError>(reply(tenant, streams).failure(), "$status $streams")

          assertEquals(beforeTheSecret + MASK, error.body, "$secret $status streaming=$streams")
        }
      }
    }
  }

  @Test
  fun anErrorAlreadyInMemoryIsCutTheSameWay() {
    val beforeTheSecret = ".".repeat(CAP - 2)
    hostAnswers(200, EVENTS) { "data: $beforeTheSecret$it${".".repeat(CAP)}\n\n" }
    val insideTheStream = reply("acme-tenant-7", streams = true).failure()
    hostAnswers(200, JSON) { beforeTheSecret + it + ".".repeat(CAP) }
    val noReply = reply("acme-tenant-7", streams = false).failure()

    listOf(insideTheStream, noReply).forEach {
      assertEquals(beforeTheSecret + MASK, assertIs<ModelApiError.HostError>(it).body)
    }
  }

  @Test
  fun aShortBodyPaddedPastTheCutNeverSaysPartOfASecret() {
    hostAnswers(500, "text/plain") { " ".repeat(CAP - 2) + it }

    val error = assertIs<ModelApiError.HostError>(reply("acme-tenant-7", streams = false).failure())

    assertFalse("ac" in error.toString())
  }

  @Test
  fun aBodyIsCutByItsCharactersNotItsBytes() {
    val underTheCap = "错".repeat(CAP / 2)
    hostAnswers(500, JSON) { """{"error":{"message":"$underTheCap"}}""" }
    listOf("acme-tenant-7", LONG_TENANT).forEach { tenant ->
      val error = assertIs<ModelApiError.HostError>(reply(tenant, streams = false).failure())
      assertEquals("""{"error":{"message":"$underTheCap"}}""", error.body)
      assertEquals(underTheCap, error.hostMessage)
    }

    val beforeTheSecret = "错".repeat(CAP - 2)
    hostAnswers(500, "text/plain") { beforeTheSecret + it + "错".repeat(CAP) }
    listOf("acme-tenant-7", LONG_TENANT).forEach { tenant ->
      val error = assertIs<ModelApiError.HostError>(reply(tenant, streams = false).failure())
      assertEquals(beforeTheSecret + MASK, error.body)
      assertNull(error.hostMessage)
    }
  }

  @Test
  fun aHostThatDropsMidBodyIsUnreachableAndShowsNothingItSent() {
    listOf(500, 200).forEach { status ->
      listOf(true, false).forEach { streams ->
        hostDropsTheConnectionAfter(status) { "no tenant ${it.dropLast(1)}" }
        assertEquals(ModelApiError.Unreachable, reply("acme-tenant-7", streams).failure(), "$status $streams")
      }
    }
  }

  @Test
  fun aBodyThatBrokeOffBeforeItWasReadIsNeverTakenAsWhole() = runBlocking<Unit> {
    val broken = ByteChannel()
    broken.writeStringUtf8("no tenant acme-ten")
    broken.flush()
    broken.close(IOException("connection reset"))

    assertFailsWith<IOException> { Scrubber(setOf("acme-tenant-7")).errorBody(broken) }
  }

  @Test
  fun aReplyOverTheWholeReplyLimitFailsAndIsShownCut() {
    val start = ".".repeat(CAP)
    hostAnswers(200, JSON) { start.padEnd(WHOLE_REPLY_MAX_BYTES.toInt() + 1, '.') }

    val error = assertIs<ModelApiError.HostError>(reply("acme", streams = false).failure())

    assertEquals(start, error.body)
  }

  @Test
  fun aReplyAndAModelListLongerThanTheCutArriveWhole() {
    val text = "word ".repeat(CAP)
    hostAnswers(200, JSON) { """{"choices":[{"message":{"content":"$text"},"finish_reason":"stop"}]}""" }
    assertEquals(text, reply("acme", streams = false).text())

    val ids = List(CAP) { "model-$it" }
    hostAnswers(200, JSON) { ids.joinToString(",", """{"data":[""", "]}") { id -> """{"id":"$id"}""" } }
    assertEquals(ids, assertIs<ProbeResult.Done<List<HostModel>>>(modelList("acme")).value.map(HostModel::id))
  }
}
