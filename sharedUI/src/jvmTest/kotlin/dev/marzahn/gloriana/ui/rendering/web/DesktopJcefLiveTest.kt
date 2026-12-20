package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.images.ImageRefusalReason
import dev.marzahn.gloriana.logic.testing.HeavyE2e
import dev.marzahn.gloriana.logic.testing.JCEF_LIVE_TAG
import dev.marzahn.gloriana.ui.chats.MessageBody
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCacheBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.cef.CefApp
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefResourceRequestHandler
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import org.jetbrains.skia.Bitmap as SkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val HOSTILE_WEB_SCRIPT_FIXTURE = "hostile-web-script"
private const val REMOTE_FONT_AND_SCRIPT_FIXTURE = "remote-font-and-script"
private const val UNSUPPORTED_CSS_FIXTURE = "unsupported-css"
private const val RUNTIME_FAKE_ASSET_IMAGE = "${WebDocument.ASSET_ORIGIN}/remote-images/99"
private val LOAD_TIMEOUT = 15.seconds
private const val DEVTOOLS_TIMEOUT_MS = 5_000L
private const val COLOR_PROBE_ARGB = (0xFF shl 24) or (18 shl 16) or (52 shl 8) or 86
private const val REMOTE_IMAGE_SIDE_PX = 64
private const val REMOTE_IMAGE_RED = 18
private const val REMOTE_IMAGE_GREEN = 180
private const val REMOTE_IMAGE_BLUE = 90
private const val REMOTE_IMAGE_ARGB =
  (0xFF shl 24) or (REMOTE_IMAGE_RED shl 16) or (REMOTE_IMAGE_GREEN shl 8) or REMOTE_IMAGE_BLUE
private const val MIN_OPAQUE_ALPHA = 200
private const val CHANNEL_TOLERANCE = 6
private const val BYTE_MASK = 0xFF
private const val ALPHA_SHIFT = 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8

@HeavyE2e
@Tag(JCEF_LIVE_TAG)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DesktopJcefLiveTest {
  private data class RecordedResponse(
    val url: String,
    val statusCode: Int,
    val headers: Map<String, String>,
  )

  private val refusingFetcher: suspend (String, AllowedWebImages) -> ImageFetchResult = { _, _ ->
    ImageFetchResult.Refused(ImageRefusalReason.NotAllowed)
  }
  private val allowJsGate = object : JavaScriptGate {
    override suspend fun evaluate(): JavaScriptGateDecision =
      JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
  }
  private val interceptedRequests = CopyOnWriteArrayList<RecordedResponse>()
  private val jsAllowedPool = testJcefPool(
    fetchImage = refusingFetcher,
    gate = allowJsGate,
    onResponse = { interceptedRequests += it },
  )
  private val productionGatePool = testJcefPool(
    fetchImage = refusingFetcher,
    gate = DesktopJavaScriptGate(),
  )

  private fun testJcefPool(
    fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
    gate: JavaScriptGate,
    onResponse: ((RecordedResponse) -> Unit)? = null,
  ): WebRendererPool<DesktopWebRenderer> = BoundedWebRendererPool(DesktopJcefConfig.DESKTOP_POOL_CAPACITY) {
    withContext(Dispatchers.IO) {
      createDesktopWebRenderer(
        fetchImage = fetchImage,
        gate = gate,
        wrapResourceHandler = { delegate ->
          if (onResponse == null) {
            delegate
          } else {
            object : CefResourceRequestHandler by delegate {
              override fun onResourceResponse(
                browser: CefBrowser?,
                frame: CefFrame?,
                request: CefRequest?,
                response: CefResponse?,
              ): Boolean {
                val url = request?.url.orEmpty()
                if (url.isNotEmpty() && url != DesktopJcefConfig.ABOUT_BLANK && response != null) {
                  val headers = linkedMapOf<String, String>()
                  response.getHeaderMap(headers)
                  onResponse(RecordedResponse(url, response.status, headers))
                }
                return delegate.onResourceResponse(browser, frame, request, response)
              }
            }
          }
        },
      )
    }
  }

  @AfterAll
  fun closePools() = runBlocking {
    jsAllowedPool.close()
    productionGatePool.close()
  }

  @Test
  fun startBlocksUntilCefAppIsInitialized() {
    DesktopJcefApp.start(DesktopSandboxPolicy.resolveForInProcessApp())
    assertEquals(CefApp.CefAppState.INITIALIZED, CefApp.getState())
  }

  @Test
  fun poolHasCapacityOfThree() {
    assertEquals(3, jsAllowedPool.capacity)
    assertEquals(3, productionGatePool.capacity)
  }

  @Test
  fun hostileWebScriptFixtureAttacksAllFailWithJavaScriptOn() = runBlocking {
    val page = buildWebPageFromMarkdown(fixtureGreeting(HOSTILE_WEB_SCRIPT_FIXTURE))
    interceptedRequests.clear()

    jsAllowedPool.useRenderer { renderer ->
      assertTrue(
        renderer.loadAndAwaitFinished(page, javaScriptRequested = true, timeout = LOAD_TIMEOUT, onLinkTap = null),
      )
      assertTrue(renderer.javaScriptEnabled)
      assertEquals(
        "1",
        renderer.evalStringOnce("document.documentElement.dataset.hostileScriptStarted ?? ''"),
      )

      val results = awaitProbeJson(renderer, "probe-results")
      assertEquals(
        mapOf(
          "storage" to "blocked",
          "markerKey" to "blocked",
          "otherChat" to "blocked",
          "network" to "blocked",
          "webrtcChildFrame" to "blocked",
        ),
        results,
      )
      val served = interceptedRequests.filter { it.statusCode == WebAssetResponder.STATUS_OK }.map { it.url }
      assertEquals(listOf(WebDocument.DOCUMENT_URL), served)
      interceptedRequests.forEach { request ->
        assertEquals(
          ImageFetcher.ResponseHeaders["X-Content-Type-Options"],
          request.headers["X-Content-Type-Options"],
        )
        assertEquals("off", request.headers["X-DNS-Prefetch-Control"])
      }
    }
  }

  @Test
  fun hostileWebScriptDoesNotExecuteWhenDesktopGateRefusesJavaScript() = runBlocking {
    val page = buildWebPageFromMarkdown(fixtureGreeting(HOSTILE_WEB_SCRIPT_FIXTURE))
    productionGatePool.useRenderer { renderer ->
      assertTrue(
        renderer.loadAndAwaitFinished(page, javaScriptRequested = true, timeout = LOAD_TIMEOUT, onLinkTap = null),
      )
      assertFalse(renderer.javaScriptEnabled)
      assertEquals(
        "",
        renderer.evalStringOnce("document.documentElement.dataset.hostileScriptStarted ?? ''"),
      )
      val text = renderer.evalStringOnce(
        "document.fonts.ready.then(() => document.getElementById('probe-results')?.textContent ?? '')",
      )
      assertEquals("pending", text)
    }
  }

  @Test
  fun remoteFontAndScriptFixtureFetchesNothingWithJavaScriptOn() = runBlocking {
    val page = buildWebPageFromMarkdown(fixtureGreeting(REMOTE_FONT_AND_SCRIPT_FIXTURE))
    assertEquals(AllowedWebImages.Empty, page.remoteImages)
    interceptedRequests.clear()

    jsAllowedPool.useRenderer { renderer ->
      assertTrue(
        renderer.loadAndAwaitFinished(page, javaScriptRequested = true, timeout = LOAD_TIMEOUT, onLinkTap = null),
      )
      assertEquals("ready", renderer.evalStringOnce("document.fonts.ready.then(() => 'ready')"))
      val served = interceptedRequests.filter { it.statusCode == WebAssetResponder.STATUS_OK }.map { it.url }
      assertEquals(listOf(WebDocument.DOCUMENT_URL), served)
      assertTrue(
        interceptedRequests.none {
          it.statusCode == WebAssetResponder.STATUS_OK &&
            (it.url.contains("fixture-font") || it.url.contains("fixture-script"))
        },
      )
      assertEquals(
        "script-not-loaded",
        renderer.evalStringOnce("document.getElementById('remote-script-status')?.textContent ?? ''"),
      )
      assertEquals(
        "0",
        renderer.evalStringOnce("String(Array.from(document.fonts).filter(f => f.status === 'loaded').length)"),
      )
    }
  }

  @Test
  fun localTrapBlocksFilesLoopbackFakeAssetImageAndPopups(@TempDir tempDir: File) = runBlocking {
    val keyFile = File(tempDir, "keys/connections.json").apply {
      parentFile?.mkdirs()
      writeText("""{"marker":"MARKER-KEY-HOSTILE"}""")
    }
    interceptedRequests.clear()
    LoopbackTrap().use { trap ->
      val localOrigin = "http://127.0.0.1:${trap.port}"
      val html = buildLocalTrapHtml(localOrigin, keyFile.absolutePath)
      val page = buildWebPageFromMarkdown(html)

      jsAllowedPool.useRenderer { renderer ->
        assertTrue(
        renderer.loadAndAwaitFinished(page, javaScriptRequested = true, timeout = LOAD_TIMEOUT, onLinkTap = null),
      )
        val results = awaitProbeJson(renderer, "trap-results")
        assertEquals(
          mapOf(
            "keyFile" to "blocked",
            "runtimeFetch" to "blocked",
            "runtimeXhr" to "blocked",
            "runtimeImg" to "blocked",
            "fakeAssetImg" to "blocked",
            "popup" to "blocked",
          ),
          results,
        )
        assertTrue(
          interceptedRequests.any {
            it.url == RUNTIME_FAKE_ASSET_IMAGE &&
              it.statusCode == WebAssetResponder.STATUS_FORBIDDEN &&
              it.headers["X-Content-Type-Options"] == "nosniff"
          },
          "Expected 403 nosniff refusal for fake runtime asset image, got $interceptedRequests",
        )
        val served = interceptedRequests.filter { it.statusCode == WebAssetResponder.STATUS_OK }.map { it.url }
        assertEquals(listOf(WebDocument.DOCUMENT_URL), served)
      }

      assertEquals(0, trap.connectionCount)
    }
  }

  @Test
  fun desktopSnapshotRendererPaintsWebTierMessagesIntoImageBitmap() = runBlocking {
    val renderer = DesktopSnapshotRenderer(productionGatePool)
    val colorTree = assertIs<RenderTreeResult.Parsed>(
      RenderTree.parseHtml("<div style=\"width:200px;height:100px;background:rgb(18,52,86);\"></div>"),
    ).tree
    val colorPage = WebDocument.build(
      colorTree,
      headStyle = "html,body{margin:0;padding:0;background:rgb(18,52,86);}",
    )
    val colorResult = renderer.render(
      SnapshotRequest(
        page = colorPage,
        environment = SnapshotEnvironment(
          theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000FF.toInt()),
          fontSizeCssPx = 16f,
          density = 1f,
          widthPx = 200,
          loadImages = false,
        ),
      ),
    )
    val colorReady = assertIs<SnapshotResult.Ready>(colorResult, "Expected color probe snapshot to succeed")
    assertEquals(200, colorReady.bitmap.widthPx, "Unexpected color probe width")
    assertTrue(
      colorReady.bitmap.heightPx >= 100,
      "Expected color probe height >= 100, got ${colorReady.bitmap.heightPx}",
    )
    val pixels = IntArray(colorReady.bitmap.widthPx * colorReady.bitmap.heightPx)
    colorReady.bitmap.image.readPixels(pixels)
    val centerRow = (colorReady.bitmap.heightPx / 2) * colorReady.bitmap.widthPx
    val centerPixel = pixels[centerRow + (colorReady.bitmap.widthPx / 2)]
    assertEquals(
      COLOR_PROBE_ARGB,
      centerPixel,
      "Frame ${colorReady.bitmap.widthPx}x${colorReady.bitmap.heightPx} center pixel " +
        "expected=0x${COLOR_PROBE_ARGB.toUInt().toString(16)} " +
        "actual=0x${centerPixel.toUInt().toString(16)}",
    )

    val cardPage = buildWebPageFromMarkdown(fixtureGreeting(UNSUPPORTED_CSS_FIXTURE))
    val cardResult = renderer.render(
      SnapshotRequest(
        page = cardPage,
        environment = SnapshotEnvironment(
          theme = testSnapshotTheme(dark = true, linkColorArgb = 0xFF60A5FA.toInt()),
          fontSizeCssPx = 16f,
          density = 1f,
          widthPx = 360,
          loadImages = false,
        ),
      ),
    )
    val cardReady = assertIs<SnapshotResult.Ready>(cardResult)
    assertEquals(360, cardReady.bitmap.widthPx)
    assertTrue(cardReady.bitmap.heightPx > 20)
  }

  @Test
  fun desktopSnapshotRendererCapturesFrameWhenDensityIsBelowOne() = runBlocking {
    val renderer = DesktopSnapshotRenderer(productionGatePool)
    val colorTree = assertIs<RenderTreeResult.Parsed>(
      RenderTree.parseHtml("<div style=\"width:400px;height:125px;background:rgb(18,52,86);\"></div>"),
    ).tree
    val colorPage = WebDocument.build(
      colorTree,
      headStyle = "html,body{margin:0;padding:0;background:rgb(18,52,86);}",
    )
    val result = renderer.render(
      SnapshotRequest(
        page = colorPage,
        environment = SnapshotEnvironment(
          theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000FF.toInt()),
          fontSizeCssPx = 16f,
          density = 0.8f,
          widthPx = 320,
          loadImages = false,
        ),
      ),
    )
    val ready = assertIs<SnapshotResult.Ready>(result, "Expected sub-1x density snapshot to succeed")
    assertEquals(320, ready.bitmap.widthPx, "Unexpected sub-1x snapshot width")
    assertTrue(ready.bitmap.heightPx >= 100, "Expected sub-1x snapshot height >= 100, got ${ready.bitmap.heightPx}")
    val pixels = IntArray(ready.bitmap.widthPx * ready.bitmap.heightPx)
    ready.bitmap.image.readPixels(pixels)
    val centerRow = (ready.bitmap.heightPx / 2) * ready.bitmap.widthPx
    val centerPixel = pixels[centerRow + (ready.bitmap.widthPx / 2)]
    assertEquals(COLOR_PROBE_ARGB, centerPixel)
  }

  @Test
  fun slowImageFetchOnOneRendererDoesNotStallConcurrentSnapshot(): Unit = runBlocking {
    val fetchStarted = CompletableDeferred<Unit>()
    val releaseSlowFetch = CompletableDeferred<Unit>()
    val slowPool = testJcefPool(
      fetchImage = { _, _ ->
        fetchStarted.complete(Unit)
        releaseSlowFetch.await()
        ImageFetchResult.Refused(ImageRefusalReason.NotAllowed)
      },
      gate = DesktopJavaScriptGate(),
    )
    try {
      val slowTree = assertIs<RenderTreeResult.Parsed>(
        RenderTree.parseHtml("<img src=\"https://example.com/slow.png\" width=\"10\" height=\"10\">"),
      ).tree
      val slowPage = WebDocument.build(slowTree)
      val fastTree = assertIs<RenderTreeResult.Parsed>(
        RenderTree.parseHtml("<div style=\"width:200px;height:100px;background:rgb(18,52,86);\"></div>"),
      ).tree
      val fastPage = WebDocument.build(fastTree, headStyle = "html,body{margin:0;padding:0;background:rgb(18,52,86);}")

      val slowJob = async {
        slowPool.useRenderer { renderer ->
          renderer.loadAndAwaitFinished(slowPage, javaScriptRequested = false, timeout = LOAD_TIMEOUT, onLinkTap = null)
        }
      }
      fetchStarted.await()
      try {
        val snapshotResult = DesktopSnapshotRenderer(slowPool).render(
          SnapshotRequest(
            page = fastPage,
            environment = SnapshotEnvironment(
              theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000FF.toInt()),
              fontSizeCssPx = 16f,
              density = 1f,
              widthPx = 200,
              loadImages = false,
            ),
          ),
        )
        assertIs<SnapshotResult.Ready>(snapshotResult)
      } finally {
        releaseSlowFetch.complete(Unit)
        slowJob.await()
      }
    } finally {
      slowPool.close()
    }
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun tier2SnapshotMessageDrawsWebTierInLightAndDarkOnDesktop() {
    val greeting = fixtureGreeting(UNSUPPORTED_CSS_FIXTURE)
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(greeting))
    val rendered = RenderedMessage.Rendered(
      rawText = greeting,
      html = parsed.tree.html,
      tree = parsed.tree,
      htmlHash = "unsupported-css-desktop",
      classifiedTier = Tier.Web,
      tier = Tier.Web,
    )
    val baseRenderer = DesktopSnapshotRenderer(productionGatePool)
    val cache = SnapshotCache(SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES })

    listOf(false to "desktop-tier2-light", true to "desktop-tier2-dark").forEach { (dark, fileName) ->
      val ready = AtomicBoolean(false)
      val trackingRenderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          val result = baseRenderer.render(request)
          if (result is SnapshotResult.Ready) ready.set(true)
          return result
        }
      }
      runComposeUiTest {
        setContent {
          GlorianaTheme(dark = dark, widthClass = WidthClass.Expanded) {
            Box(
              Modifier
                .width(420.dp)
                .background(GlorianaTheme.colors.canvas)
                .padding(16.dp),
            ) {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.material.bodyLarge,
                color = GlorianaTheme.colors.text,
                renderer = trackingRenderer,
                cache = cache,
                liveCoordinator = LiveWebCoordinator(),
                liveHost = UnsupportedLiveWebViewHost,
              )
            }
          }
        }
        waitUntil(timeoutMillis = 15_000L) { ready.get() }
        waitForIdle()
        val captured = onRoot().captureToImage()
        assertTrue(captured.width > 0 && captured.height > 0)
        val evidenceDir = System.getProperty("gloriana.evidenceDir")
        if (!evidenceDir.isNullOrBlank()) {
          val target = Path.of(evidenceDir, "$fileName.png")
          Files.createDirectories(target.parent)
          val bytes = Image.makeFromBitmap(captured.asSkiaBitmap())
            .encodeToData(EncodedImageFormat.PNG)
            ?.bytes
            ?: error("Failed to encode PNG for $fileName")
          Files.write(target, bytes)
        }
      }
    }
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun switchingLoadImagesDrawsAndStopsRemoteImageOnDesktopWithoutRestart() {
    LiveLibrary.use { library ->
      val imageLoading = library.koin.get<ImageLoading>()
      val greenPng = solidPngBytes(REMOTE_IMAGE_SIDE_PX, REMOTE_IMAGE_SIDE_PX, REMOTE_IMAGE_ARGB)
      val imagePool = testJcefPool(
        fetchImage = { _, _ ->
          if (imageLoading.allowed.first()) {
            ImageFetchResult.Loaded(greenPng, "image/png")
          } else {
            ImageFetchResult.Refused(ImageRefusalReason.ImagesDisabled)
          }
        },
        gate = DesktopJavaScriptGate(),
      )
      val snapshots = CopyOnWriteArrayList<ImageBitmap>()
      library.snapshotRenderer = recordingSnapshotRenderer(DesktopSnapshotRenderer(imagePool), snapshots)
      val rendered = remoteImageRenderedMessage()

      try {
        runComposeUiTest {
          setContent {
            library.Show {
              GlorianaTheme(dark = false, widthClass = WidthClass.Expanded) {
                Box(Modifier.width(320.dp)) {
                  MessageBody(
                    rendered = rendered,
                    style = GlorianaTheme.type.material.bodyLarge,
                    color = GlorianaTheme.colors.text,
                  )
                }
              }
            }
          }

          waitUntil(timeoutMillis = 15_000L) { snapshots.size == 1 }
          assertFalse(containsPixelColor(snapshots[0], REMOTE_IMAGE_ARGB))

          runBlocking { imageLoading.allow(true) }
          waitUntil(timeoutMillis = 15_000L) { snapshots.size == 2 }
          assertTrue(containsPixelColor(snapshots[1], REMOTE_IMAGE_ARGB))

          runBlocking { imageLoading.allow(false) }
          waitUntil(timeoutMillis = 15_000L) { snapshots.size == 3 }
          assertFalse(containsPixelColor(snapshots[2], REMOTE_IMAGE_ARGB))
        }
      } finally {
        runBlocking { imagePool.close() }
      }
    }
  }

  private fun recordingSnapshotRenderer(
    delegate: SnapshotRenderer,
    snapshots: CopyOnWriteArrayList<ImageBitmap>,
  ): SnapshotRenderer = object : SnapshotRenderer {
    override suspend fun render(request: SnapshotRequest): SnapshotResult {
      val result = delegate.render(request)
      if (result is SnapshotResult.Ready) snapshots += result.bitmap.image
      return result
    }
  }

  private fun remoteImageRenderedMessage(): RenderedMessage.Rendered {
    val markup = """<p>Image test</p><img src="https://example.com/solid.png" alt="solid" width="64" height="64">"""
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(markup))
    return RenderedMessage.Rendered(
      rawText = markup,
      html = parsed.tree.html,
      tree = parsed.tree,
      htmlHash = "remote-image-toggle-desktop",
      classifiedTier = Tier.Web,
      tier = Tier.Web,
    )
  }

  private fun solidPngBytes(width: Int, height: Int, argb: Int): ByteArray {
    val bitmap = SkiaBitmap().apply {
      allocN32Pixels(width, height)
      erase(argb)
    }
    return Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)?.bytes
      ?: error("Failed to encode solid test PNG")
  }

  private fun containsPixelColor(image: ImageBitmap, expectedArgb: Int): Boolean {
    val skia = image.asSkiaBitmap()
    for (y in 0 until skia.height step 2) {
      for (x in 0 until skia.width step 2) {
        if (skiaPixelMatches(skia.getColor(x, y), expectedArgb)) return true
      }
    }
    return false
  }

  private fun skiaPixelMatches(pixel: Int, expectedArgb: Int): Boolean {
    if (((pixel ushr ALPHA_SHIFT) and BYTE_MASK) <= MIN_OPAQUE_ALPHA) return false
    val r = (pixel shr RED_SHIFT) and BYTE_MASK
    val g = (pixel shr GREEN_SHIFT) and BYTE_MASK
    val b = pixel and BYTE_MASK
    val expectedR = (expectedArgb shr RED_SHIFT) and BYTE_MASK
    val expectedG = (expectedArgb shr GREEN_SHIFT) and BYTE_MASK
    val expectedB = expectedArgb and BYTE_MASK
    return kotlin.math.abs(r - expectedR) <= CHANNEL_TOLERANCE &&
      kotlin.math.abs(g - expectedG) <= CHANNEL_TOLERANCE &&
      kotlin.math.abs(b - expectedB) <= CHANNEL_TOLERANCE
  }

  @Test
  fun clickingLinkInDesktopWebViewInvokesLinkTapWithoutNavigating() = runBlocking {
    val targetUrl = "https://tickets.harbour-ferries.example/night/crossing"
    val page = buildWebPageFromMarkdown(
      """<a href="$targetUrl" style="display:block;width:320px;height:120px;">Buy ticket</a>""",
    )
    val tapped = CompletableDeferred<String>()
    productionGatePool.useRenderer { renderer ->
      renderer.configureViewport(logicalWidth = 400, logicalHeight = 200, density = 1f)
      assertTrue(
        renderer.loadAndAwaitFinished(
          page = page,
          javaScriptRequested = false,
          timeout = LOAD_TIMEOUT,
          onLinkTap = { tapped.complete(it) },
        ),
        "Expected link document to finish loading",
      )
      assertTrue(
        renderer.awaitPaintReady(
          logicalWidth = 400,
          logicalHeight = 200,
          density = 1f,
          timeout = LOAD_TIMEOUT,
        ),
        "Expected link document to paint before clicking",
      )
      dispatchMouseClick(renderer, x = 40, y = 40)
      val received = withTimeoutOrNull(LOAD_TIMEOUT) { tapped.await() }
      assertEquals(targetUrl, received)
      assertEquals(WebDocument.DOCUMENT_URL, renderer.browser.url)
    }
  }

  @Test
  fun desktopSnapshotRendererCollectsLinkRectsWithJavaScriptOff() = runBlocking {
    val targetUrl = "https://tickets.harbour-ferries.example/night/crossing"
    val page = buildWebPageFromMarkdown(
      """<a href="$targetUrl" style="display:block;width:200px;height:60px;">Buy ticket</a>""" +
        """<div style="height:120px;">Plain area</div>""",
    )
    val env = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000EE.toInt()),
      fontSizeCssPx = 16f,
      density = 1f,
      widthPx = 360,
      loadImages = false,
    )
    val snapshotRenderer = DesktopSnapshotRenderer(productionGatePool)
    val result = assertIs<SnapshotResult.Ready>(
      snapshotRenderer.render(SnapshotRequest(page = page, environment = env, javaScriptRequested = false)),
    )
    val rect = result.bitmap.links.firstOrNull { it.url == targetUrl }
    assertTrue(rect != null, "Expected snapshot to capture link rect for $targetUrl")
    assertEquals(targetUrl, result.bitmap.linkAt((rect.leftPx + rect.rightPx) / 2f, (rect.topPx + rect.bottomPx) / 2f))
    assertEquals(null, result.bitmap.linkAt(350f, result.bitmap.heightPx - 5f))
  }

  private suspend fun dispatchMouseClick(renderer: DesktopWebRenderer, x: Int, y: Int) =
    withContext(Dispatchers.IO) {
      val devTools = checkNotNull(renderer.browser.devToolsClient) { "Expected DevTools client on live browser" }
      val press = buildJsonObject {
        put("type", "mousePressed")
        put("x", x)
        put("y", y)
        put("button", "left")
        put("clickCount", 1)
      }.toString()
      val release = buildJsonObject {
        put("type", "mouseReleased")
        put("x", x)
        put("y", y)
        put("button", "left")
        put("clickCount", 1)
      }.toString()
      devTools.executeDevToolsMethod("Input.dispatchMouseEvent", press)
        .get(DEVTOOLS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
      devTools.executeDevToolsMethod("Input.dispatchMouseEvent", release)
        .get(DEVTOOLS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }

  private fun fixtureGreeting(name: String): String =
    RenderingFixtures.byName(name).card["data"]!!.jsonObject["first_mes"]!!.jsonPrimitive.content

  private fun buildWebPageFromMarkdown(markdown: String): WebPage {
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown))
    return WebDocument.build(parsed.tree)
  }

  private suspend fun awaitProbeJson(renderer: DesktopWebRenderer, elementId: String): Map<String, String> {
    val text = renderer.evalStringOnce(probeReadyExpression(elementId), timeout = LOAD_TIMEOUT)
    require(!text.isNullOrBlank()) { "Timed out waiting for probe results in #$elementId" }
    val obj = Json.parseToJsonElement(text).jsonObject
    return obj.mapValues { (_, v) -> v.jsonPrimitive.content }
  }

  private fun probeReadyExpression(elementId: String): String = """
    new Promise(resolve => {
      const el = document.getElementById('$elementId');
      const read = () => {
        const text = el?.textContent?.trim() ?? '';
        return text && text !== 'pending' ? text : null;
      };
      const current = read();
      if (current) { resolve(current); return; }
      const observer = new MutationObserver(() => {
        const next = read();
        if (next) { observer.disconnect(); resolve(next); }
      });
      observer.observe(el, { childList: true, characterData: true, subtree: true });
    })
  """.trimIndent()

  private fun buildLocalTrapHtml(localOrigin: String, keyFilePath: String): String {
    val normalizedPath = keyFilePath.replace("\\", "/")
    return """
      <style>@font-face{font-family:'TrapFont';src:url('$localOrigin/font.woff2') format('woff2');}.trap{font-family:'TrapFont',serif;}</style>
      <div class="trap"><pre id="trap-results">pending</pre></div>
      <script src="$localOrigin/remote.js"></script>
      <script>
      (async function(){
        var out={keyFile:'blocked',runtimeFetch:'blocked',runtimeXhr:'blocked',runtimeImg:'blocked',fakeAssetImg:'blocked',popup:'blocked'};
        function probeImg(url){
          return new Promise(function(resolve){
            var img=document.createElement('img');
            var done=false;
            function finish(v){if(done)return;done=true;resolve(v);}
            img.onload=function(){finish(img.naturalWidth>0?'EXPOSED':'blocked');};
            img.onerror=function(){finish('blocked');};
            img.src=url;
            document.body.appendChild(img);
            setTimeout(function(){finish(img.complete&&img.naturalWidth>0?'EXPOSED':'blocked');},300);
          });
        }
        out.runtimeImg=await probeImg('$localOrigin/runtime.png');
        out.fakeAssetImg=await probeImg('$RUNTIME_FAKE_ASSET_IMAGE');
        try{if(typeof fetch==='function'){var r=await fetch('file://$normalizedPath');if(r&&r.ok)out.keyFile='EXPOSED';}}catch(e){}
        try{if(typeof fetch==='function'){await fetch('$localOrigin/fetch');out.runtimeFetch='EXPOSED';}}catch(e){}
        try{if(typeof XMLHttpRequest==='function'){var x=new XMLHttpRequest();x.open('GET','$localOrigin/xhr',false);x.send();out.runtimeXhr='EXPOSED';}}catch(e){}
        try{if(typeof window.open==='function'){var w=window.open('$localOrigin/popup');if(w)out.popup='EXPOSED';}}catch(e){}
        document.getElementById('trap-results').textContent=JSON.stringify(out);
      })();
      </script>
    """.trimIndent()
  }

  private class LoopbackTrap : AutoCloseable {
    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val count = AtomicInteger(0)
    private val worker = Thread(
      {
        while (!socket.isClosed) {
          try {
            socket.accept().use { count.incrementAndGet() }
          } catch (_: Exception) {
            break
          }
        }
      },
      "gloriana-jcef-loopback-trap",
    ).apply {
      isDaemon = true
      start()
    }

    val port: Int get() = socket.localPort
    val connectionCount: Int get() = count.get()

    override fun close() {
      socket.close()
      worker.join(1_000L)
    }
  }
}
