package dev.marzahn.gloriana.logic.images

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.parallel.Isolated
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private val Pixel = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

@Isolated
class RemoteImagesTest {
  private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
    createContext("/pixel.png") { exchange ->
      exchange.sendResponseHeaders(200, Pixel.size.toLong())
      exchange.responseBody.use { it.write(Pixel) }
    }
    createContext("/huge.png") { exchange ->
      exchange.sendResponseHeaders(200, 0)
      exchange.responseBody.use { body ->
        val chunk = ByteArray(64 * 1024)
        repeat((MAX_IMAGE_BYTES / chunk.size + 1).toInt()) { body.write(chunk) }
      }
    }
    createContext("/broken-off.png") { exchange ->
      exchange.sendResponseHeaders(200, MAX_IMAGE_BYTES)
      exchange.responseBody.write(Pixel)
      exchange.responseBody.flush()
      exchange.close()
    }
    createContext("/missing.png") { exchange ->
      exchange.sendResponseHeaders(404, -1)
      exchange.close()
    }
    start()
  }
  private val images = RemoteImages(HttpClient(OkHttp), flowOf(true))
  private val client = publicImageClient()
  private val publicImages = RemoteImages(client, flowOf(true))

  private fun at(path: String) = "http://127.0.0.1:${server.address.port}$path"

  @AfterEach
  fun stop() = server.stop(0)

  @Test
  fun anImageAtAnAddressIsFetched() = runBlocking {
    assertContentEquals(Pixel, images.bytesOf(at("/pixel.png")))
  }

  @Test
  fun anImageOverTenMegabytesOrAnAnswerThatIsNoImageGivesNothing() = runBlocking {
    assertNull(images.bytesOf(at("/huge.png")))
    assertNull(images.bytesOf(at("/missing.png")))
    assertNull(images.bytesOf("http://127.0.0.1:1/closed.png"))
  }

  @Test
  fun anImageTheHostBreaksOffGivesNothing() = runBlocking {
    assertNull(images.bytesOf(at("/broken-off.png")))
  }

  @Test
  fun onlyWebAddressesAreFetched() = runBlocking {
    assertNull(images.bytesOf("file:///etc/hosts"))
    assertNull(images.bytesOf("not a url"))
  }

  @Test
  fun aBase64ImageDataUriIsDecodedWithoutTheNetwork() = runBlocking {
    assertContentEquals(Pixel, images.bytesOf("data:image/png;base64,${Base64.Default.encode(Pixel)}"))
    assertNull(images.bytesOf("data:text/plain;base64,${Base64.Default.encode(Pixel)}"))
    assertNull(images.bytesOf("data:image/png;base64,%%%"))
    assertNull(images.bytesOf("data:image/svg+xml,<svg/>"))
  }

  @Test
  fun nothingIsFetchedOrDecodedWhileLoadImagesIsOff() = runBlocking {
    val off = RemoteImages(HttpClient(OkHttp), flowOf(false))
    assertNull(off.bytesOf(at("/pixel.png")))
    assertNull(off.bytesOf("data:image/png;base64,${Base64.Default.encode(Pixel)}"))
  }

  @Test
  fun theImageClientReachesNoLoopbackOrLocalNetworkHost() = runBlocking {
    val port = server.address.port
    listOf(
      "https://127.0.0.1:$port/pixel.png",
      "https://localhost:$port/pixel.png",
      "https://[::1]:$port/pixel.png",
      "https://192.168.1.1/pixel.png",
      "https://10.0.0.1/pixel.png",
      "https://100.100.100.100/pixel.png",
      "https://[fd00::1]/pixel.png",
      "https://0.0.0.0:$port/pixel.png",
    ).forEach { url ->
      assertFailsWith<ImageHostRefused>(url) { client.get(url) }
      assertNull(publicImages.bytesOf(url))
    }
  }

  @Test
  fun theImageClientSendsNoPlainHttp() = runBlocking<Unit> {
    assertFailsWith<ImageHostRefused> { client.get("http://example.com/pixel.png") }
    assertNull(publicImages.bytesOf(at("/pixel.png")))
  }

  @Test
  fun theImageClientFetchesNothingWhileTheSystemSetsAProxy() = runBlocking<Unit> {
    val system = ProxySelector.getDefault()
    ProxySelector.setDefault(EveryAddressProxied)
    try {
      assertFailsWith<ImageHostRefused> { client.get("https://example.com/pixel.png") }
    } finally {
      ProxySelector.setDefault(system)
    }
  }

  private object EveryAddressProxied : ProxySelector() {
    override fun select(uri: URI): List<Proxy> = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)))

    override fun connectFailed(uri: URI, address: SocketAddress, failure: IOException) = Unit
  }
}
