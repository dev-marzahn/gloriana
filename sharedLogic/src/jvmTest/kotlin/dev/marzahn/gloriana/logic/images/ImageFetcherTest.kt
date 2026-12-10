package dev.marzahn.gloriana.logic.images

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

private val PngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val Woff2Bytes = byteArrayOf(0x77, 0x4F, 0x46, 0x32, 0x00, 0x01, 0x00, 0x00)
private val CssBytes = "body { color: red; }".encodeToByteArray()
private val BmpPrefixedCssBytes = "BM { color: red; padding: 12px; }".encodeToByteArray()
private const val ASSET_IMAGE_URL = "https://assets.gloriana.invalid/remote-images/0"

class ImageFetcherTest {
  private val hits = AtomicInteger(0)
  private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
    createContext("/pixel.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png; charset=binary")
      exchange.sendResponseHeaders(200, PngBytes.size.toLong())
      exchange.responseBody.use { it.write(PngBytes) }
    }
    createContext("/huge-chunked.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png")
      exchange.sendResponseHeaders(200, 0)
      exchange.responseBody.use { body ->
        val chunk = ByteArray(64 * 1024)
        repeat((MAX_IMAGE_BYTES / chunk.size + 1).toInt()) { body.write(chunk) }
      }
    }
    createContext("/huge-declared.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png")
      exchange.sendResponseHeaders(200, MAX_IMAGE_BYTES + 1)
      runCatching {
        exchange.responseBody.use { body ->
          val chunk = ByteArray(64 * 1024)
          repeat((MAX_IMAGE_BYTES / chunk.size).toInt()) { body.write(chunk) }
          body.write(0)
        }
      }
    }
    createContext("/missing.png") { exchange ->
      hits.incrementAndGet()
      exchange.sendResponseHeaders(404, -1)
      exchange.close()
    }
    createContext("/font.woff2") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "font/woff2")
      exchange.sendResponseHeaders(200, Woff2Bytes.size.toLong())
      exchange.responseBody.use { it.write(Woff2Bytes) }
    }
    createContext("/spoofed-font.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png")
      exchange.sendResponseHeaders(200, Woff2Bytes.size.toLong())
      exchange.responseBody.use { it.write(Woff2Bytes) }
    }
    createContext("/style.css") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "text/css")
      exchange.sendResponseHeaders(200, CssBytes.size.toLong())
      exchange.responseBody.use { it.write(CssBytes) }
    }
    createContext("/spoofed-css.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png")
      exchange.sendResponseHeaders(200, CssBytes.size.toLong())
      exchange.responseBody.use { it.write(CssBytes) }
    }
    createContext("/png-as-css") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "text/css")
      exchange.sendResponseHeaders(200, PngBytes.size.toLong())
      exchange.responseBody.use { it.write(PngBytes) }
    }
    createContext("/bmp-prefixed-css.png") { exchange ->
      hits.incrementAndGet()
      exchange.responseHeaders.add("Content-Type", "image/png")
      exchange.sendResponseHeaders(200, BmpPrefixedCssBytes.size.toLong())
      exchange.responseBody.use { it.write(BmpPrefixedCssBytes) }
    }
    start()
  }

  private val localClient = HttpClient(OkHttp.create { config { proxy(Proxy.NO_PROXY) } })
  private val publicClient = publicImageClient { null }
  private val localFetcher = ImageFetcher(RemoteImages(localClient, flowOf(true)))
  private val publicFetcher = ImageFetcher(RemoteImages(publicClient, flowOf(true)))

  private fun at(path: String) = "http://127.0.0.1:${server.address.port}$path"

  private fun allowed(remoteUrl: String) = AllowedWebImages(mapOf(ASSET_IMAGE_URL to remoteUrl))

  @AfterEach
  fun stop() {
    localClient.close()
    publicClient.close()
    server.stop(0)
  }

  @Test
  fun anAllowedImageIsFetchedWithItsContentType() = runBlocking {
    val result = assertIs<ImageFetchResult.Loaded>(localFetcher.fetch(ASSET_IMAGE_URL, allowed(at("/pixel.png"))))
    assertContentEquals(PngBytes, result.bytes)
    assertEquals("image/png", result.contentType)
    assertEquals(1, hits.get())
  }

  @Test
  fun aRuntimeUrlNotInTheDocumentMapIsRefusedWithoutFetching() = runBlocking {
    val map = allowed(at("/pixel.png"))
    listOf(
      "https://assets.gloriana.invalid/remote-images/1",
      "$ASSET_IMAGE_URL?exfil=secret",
      "https://example.invalid/runtime.png",
      at("/pixel.png"),
    ).forEach { runtimeUrl ->
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.NotAllowed),
        localFetcher.fetch(runtimeUrl, map),
        runtimeUrl,
      )
    }
    assertEquals(0, hits.get())
  }

  @Test
  fun nothingIsFetchedWhileLoadImagesIsOff() = runBlocking {
    HttpClient(OkHttp.create { config { proxy(Proxy.NO_PROXY) } }).use { disabledClient ->
      val disabledFetcher = ImageFetcher(RemoteImages(disabledClient, flowOf(false)))
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.ImagesDisabled),
        disabledFetcher.fetch(ASSET_IMAGE_URL, allowed(at("/pixel.png"))),
      )
    }
    assertEquals(0, hits.get())
  }

  @Test
  fun anImageOverTenMegabytesIsRefused() = runBlocking {
    assertEquals(
      ImageFetchResult.Refused(ImageRefusalReason.TooLarge),
      localFetcher.fetch(ASSET_IMAGE_URL, allowed(at("/huge-chunked.png"))),
    )
    assertEquals(
      ImageFetchResult.Refused(ImageRefusalReason.TooLarge),
      localFetcher.fetch(ASSET_IMAGE_URL, allowed(at("/huge-declared.png"))),
    )
  }

  @Test
  fun aMissingOrUnreachableImageFailsCleanly() = runBlocking {
    assertEquals(
      ImageFetchResult.Failed,
      localFetcher.fetch(ASSET_IMAGE_URL, allowed(at("/missing.png"))),
    )
    assertEquals(
      ImageFetchResult.Failed,
      localFetcher.fetch(ASSET_IMAGE_URL, allowed("http://127.0.0.1:1/closed.png")),
    )
  }

  @Test
  fun plainHttpAndNonWebUrlsAreRefused() = runBlocking {
    listOf(
      "http://example.com/pixel.png",
      at("/pixel.png"),
      "file:///etc/hosts",
      "javascript:alert(1)",
      "data:image/png;base64,iVBORw0KGgo=",
    ).forEach { url ->
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.NotHttps),
        publicFetcher.fetch(ASSET_IMAGE_URL, allowed(url)),
        url,
      )
    }
    assertEquals(0, hits.get())
  }

  @Test
  fun privateAndLocalAddressesAreRefusedOnConnect() = runBlocking {
    val port = server.address.port
    listOf(
      "https://127.0.0.1:$port/pixel.png",
      "https://localhost:$port/pixel.png",
      "https://[::1]:$port/pixel.png",
      "https://192.168.1.1/pixel.png",
      "https://10.0.0.1/pixel.png",
      "https://172.16.0.1/pixel.png",
      "https://100.64.0.1/pixel.png",
      "https://[fd00::1]/pixel.png",
      "https://0.0.0.0:$port/pixel.png",
    ).forEach { url ->
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.PrivateAddress),
        publicFetcher.fetch(ASSET_IMAGE_URL, allowed(url)),
        url,
      )
    }
  }

  @Test
  fun fontAndStylesheetResponsesAreRefusedEvenWithImageContentType() = runBlocking {
    listOf(
      "/font.woff2",
      "/spoofed-font.png",
      "/style.css",
      "/spoofed-css.png",
      "/png-as-css",
      "/bmp-prefixed-css.png",
    ).forEach { path ->
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.NotAnImage),
        localFetcher.fetch(ASSET_IMAGE_URL, allowed(at(path))),
        path,
      )
    }
    assertEquals("nosniff", ImageFetcher.ResponseHeaders["X-Content-Type-Options"])
  }

  @Test
  fun nothingIsFetchedBehindAManualSystemProxy() = runBlocking {
    publicImageClient { ProxiedSelector }.use { proxiedClient ->
      val proxiedFetcher = ImageFetcher(RemoteImages(proxiedClient, flowOf(true)))
      assertEquals(
        ImageFetchResult.Refused(ImageRefusalReason.SystemProxy),
        proxiedFetcher.fetch(ASSET_IMAGE_URL, allowed("https://example.com/pixel.png")),
      )
    }
  }

  private object ProxiedSelector : ProxySelector() {
    override fun select(uri: URI): List<Proxy> = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)))

    override fun connectFailed(uri: URI, address: SocketAddress, failure: IOException) = Unit
  }
}
