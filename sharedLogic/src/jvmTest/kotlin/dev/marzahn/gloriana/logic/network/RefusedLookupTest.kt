package dev.marzahn.gloriana.logic.network

import dev.marzahn.gloriana.logic.connection.api.OkHttpModelClients
import dev.marzahn.gloriana.logic.connection.api.OpenLocalNetwork
import dev.marzahn.gloriana.logic.images.publicImageClient
import dev.marzahn.gloriana.logic.janitor.OkHttpJanitorClients
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertFailsWith

private const val SECURE = "https://host.example/"
private const val PLAIN = "http://host.example/"

class RefusedLookupTest {
  private val refusing = Dns { throw SecurityException("Permission denied") }

  @Test
  fun aModelRequestTheSystemRefusesFailsAsAnUnknownHost() {
    val clients = OkHttpModelClients(OpenLocalNetwork, refusing)

    listOf(SECURE, PLAIN).forEach { assertUnknownHost(clients.forUrl(Url(it)), it) }
  }

  @Test
  fun aJanitorRequestTheSystemRefusesFailsAsAnUnknownHost() {
    val clients = OkHttpJanitorClients(refusing)

    listOf(SECURE, PLAIN).forEach { assertUnknownHost(clients.forUrl(Url(it)), it) }
  }

  @Test
  fun anImageRequestTheSystemRefusesFailsAsAnUnknownHost() =
    assertUnknownHost(publicImageClient(refusing) { null }, SECURE)

  private fun assertUnknownHost(client: HttpClient, url: String) = client.use {
    runBlocking<Unit> { assertFailsWith<UnknownHostException>(url) { it.get(url) } }
  }
}
