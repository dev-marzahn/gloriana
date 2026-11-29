package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.ApiFormat
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val PRINTER = "printer.local"
private const val UNROUTED_LOCAL_ADDRESS = "http://10.255.255.1/v1"

private class AskedLocalNetwork(private val answer: Boolean) : LocalNetworkAccess {
  var granted = false
  var asked = 0

  override fun granted(): Boolean = granted

  override suspend fun request(): Boolean {
    asked++
    granted = answer
    return answer
  }
}

class LocalNetworkTest {
  @TempDir
  lateinit var directory: Path

  private val stub by lazy { StubHostReplies(directory) }

  @AfterEach
  fun stopHost() = stub.close()

  private fun address(literal: String) = InetAddress.getByName(literal)

  private val lookedUp = mutableListOf<String>()

  private val printerOnThisDevice = Dns { name ->
    lookedUp += name
    if (name == PRINTER) listOf(address("127.0.0.1")) else Dns.SYSTEM.lookup(name)
  }

  private fun recordRequest(baseUrl: String = stub.host.address, timeoutSeconds: Int = 60): HostRequest {
    val connection = openedConnection(ApiFormat.OpenAiChatCompletions, baseUrl = baseUrl) {
      it.copy(timeoutSeconds = timeoutSeconds)
    }
    return checkNotNull(hostRequest(connection, HttpMethod.Get, "record", body = null))
  }

  private fun printerRequest() = recordRequest("http://$PRINTER:${Url(stub.host.address).port}")

  private fun calls(access: LocalNetworkAccess) = HostCalls(OkHttpModelClients(access, printerOnThisDevice), access)

  @Test
  fun theLocalNetworkIsThePrivateRangesButNotThisDevice() {
    listOf("10.0.2.2", "172.16.0.1", "192.168.1.20", "169.254.1.1", "100.64.0.1", "fe80::1", "fd12::1")
      .forEach { assertTrue(address(it).needsLocalNetwork(), it) }
    listOf("127.0.0.1", "::1", "8.8.8.8", "2001:4860::8888")
      .forEach { assertFalse(address(it).needsLocalNetwork(), it) }
  }

  @Test
  fun aSocketToTheLocalNetworkIsRefusedBeforeConnectingWhileAccessIsDenied() {
    val denied = AskedLocalNetwork(answer = false)

    listOf("10.0.2.2", "192.168.1.20", "fd12::1").forEach { literal ->
      LocalNetworkCheckedSockets(denied).createSocket().use { socket ->
        assertFailsWith<LocalNetworkRefused>(literal) { socket.connect(InetSocketAddress(address(literal), 1)) }
      }
    }
  }

  @Test
  fun aSocketToThisDeviceConnectsWithoutLocalNetworkAccess() {
    val denied = AskedLocalNetwork(answer = false)
    val port = Url(stub.host.address).port

    LocalNetworkCheckedSockets(denied).createSocket().use { socket ->
      socket.connect(InetSocketAddress(address("127.0.0.1"), port))
      assertTrue(socket.isConnected)
    }
  }

  @Test
  fun aDeniedRequestToALocalNetworkAddressIsAskedOnceAndSaysWhy() = runBlocking {
    val denied = AskedLocalNetwork(answer = false)
    val request = recordRequest(UNROUTED_LOCAL_ADDRESS)

    assertEquals(ModelApiError.LocalNetworkDenied, calls(denied).whole(request).error)
    assertEquals(1, denied.asked)
    assertEquals(
      listOf(ModelApiError.LocalNetworkDenied),
      calls(denied).events(request).toList().map { assertIs<HostEvent.Failed>(it).error },
    )
    assertEquals(2, denied.asked)
  }

  @Test
  fun anAllowedRequestToALocalNetworkAddressIsTriedOnTheNetworkAfterAsking() = runBlocking {
    val allowed = AskedLocalNetwork(answer = true)

    val reply = calls(allowed).whole(recordRequest(UNROUTED_LOCAL_ADDRESS, timeoutSeconds = 1))

    assertNotEquals(ModelApiError.LocalNetworkDenied, assertIs<HostReply.Failed>(reply).error)
    assertEquals(1, allowed.asked)
  }

  @Test
  fun aLocalNameIsNotLookedUpWhileAccessIsDenied() = runBlocking {
    val denied = AskedLocalNetwork(answer = false)

    assertEquals(ModelApiError.LocalNetworkDenied, calls(denied).whole(printerRequest()).error)
    assertEquals(1, denied.asked)
    assertEquals(emptyList(), lookedUp)
  }

  @Test
  fun aLocalNameIsLookedUpAndReachedOnceAccessIsAllowed() = runBlocking {
    val allowed = AskedLocalNetwork(answer = true)

    assertIs<HostReply.Body>(calls(allowed).whole(printerRequest()))
    assertEquals(1, allowed.asked)
    assertEquals(listOf(PRINTER), lookedUp)
  }

  @Test
  fun aRequestThatNeedsNoLocalNetworkAsksNothing() = runBlocking {
    val never = AskedLocalNetwork(answer = false)

    assertIs<HostReply.Body>(calls(never).whole(recordRequest()))
    assertEquals(0, never.asked)
  }
}
