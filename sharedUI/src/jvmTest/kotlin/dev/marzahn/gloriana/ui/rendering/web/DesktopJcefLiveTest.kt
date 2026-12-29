package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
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
import dev.marzahn.gloriana.ui.testing.nearWithAlpha
import dev.marzahn.gloriana.ui.testing.onWorkerThread
import dev.marzahn.gloriana.ui.testing.solidPngBytes
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val HOSTILE_WEB_SCRIPT_FIXTURE = "hostile-web-script"
private const val REMOTE_FONT_AND_SCRIPT_FIXTURE = "remote-font-and-script"
private const val UNSUPPORTED_CSS_FIXTURE = "unsupported-css"
private const val RUNTIME_FAKE_ASSET_IMAGE = "${WebDocument.ASSET_ORIGIN}/remote-images/99"
private val LOAD_TIMEOUT = 15.seconds
private val SNAPSHOT_REPORTS_FAILURE_WITHIN = 30.seconds
private const val COLOR_PROBE_ARGB = (0xFF shl 24) or (18 shl 16) or (52 shl 8) or 86
private const val REMOTE_IMAGE_SIDE_PX = 64
private const val REMOTE_IMAGE_RED = 18
private const val REMOTE_IMAGE_GREEN = 180
private const val REMOTE_IMAGE_BLUE = 90
private const val REMOTE_IMAGE_ARGB =
  (0xFF shl 24) or (REMOTE_IMAGE_RED shl 16) or (REMOTE_IMAGE_GREEN shl 8) or REMOTE_IMAGE_BLUE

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
    onWorkerThread {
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
        renderer.loader.loads(page, javaScriptRequested = true),
      )
      assertTrue(renderer.javaScriptEnabled)
      assertEquals(
        "1",
        renderer.devTools.evaluateIdempotentString("document.documentElement.dataset.hostileScriptStarted ?? ''"),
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
        renderer.loader.loads(page, javaScriptRequested = true),
      )
      assertFalse(renderer.javaScriptEnabled)
      assertEquals(
        "",
        renderer.devTools.evaluateIdempotentString("document.documentElement.dataset.hostileScriptStarted ?? ''"),
      )
      val text = renderer.devTools.evaluateIdempotentString(
        "document.fonts.ready.then(() => document.getElementById('probe-results')?.textContent ?? '')",
        awaitPromise = true,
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
        renderer.loader.loads(page, javaScriptRequested = true),
      )
      assertEquals(
        "ready",
        renderer.devTools.evaluateIdempotentString("document.fonts.ready.then(() => 'ready')", awaitPromise = true),
      )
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
        renderer.devTools.evaluateIdempotentString(
          "document.getElementById('remote-script-status')?.textContent ?? ''",
        ),
      )
      assertEquals(
        "0",
        renderer.devTools.evaluateIdempotentString(
          "String(Array.from(document.fonts).filter(f => f.status === 'loaded').length)",
        ),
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
        renderer.loader.loads(page, javaScriptRequested = true),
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
    val colorResult = renderer.render(
      SnapshotRequest(
        page = colorProbePage(widthPx = 200, heightPx = 100),
        environment = SnapshotEnvironment(
          theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000FF.toInt()),
          fontSizeCssPx = 16f,
          density = 1f,
          widthPx = 200,
          loadImages = false,
        ),
      ),
    )
    val colorProbe = colorResult.drawn()
    assertEquals(200, colorProbe.widthPx, "Unexpected color probe width")
    assertTrue(colorProbe.heightPx >= 100, "Expected color probe height >= 100, got ${colorProbe.heightPx}")
    val pixels = IntArray(colorProbe.widthPx * colorProbe.heightPx)
    colorProbe.image.readPixels(pixels)
    val centerRow = (colorProbe.heightPx / 2) * colorProbe.widthPx
    val centerPixel = pixels[centerRow + (colorProbe.widthPx / 2)]
    assertEquals(
      COLOR_PROBE_ARGB,
      centerPixel,
      "Frame ${colorProbe.widthPx}x${colorProbe.heightPx} center pixel " +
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
    val card = cardResult.drawn()
    assertEquals(360, card.widthPx)
    assertTrue(card.heightPx > 20)
  }

  @Test
  fun desktopSnapshotRendererCapturesFrameWhenDensityIsBelowOne() = runBlocking {
    val renderer = DesktopSnapshotRenderer(productionGatePool)
    val result = renderer.render(
      SnapshotRequest(
        page = colorProbePage(widthPx = 400, heightPx = 125),
        environment = SnapshotEnvironment(
          theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF0000FF.toInt()),
          fontSizeCssPx = 16f,
          density = 0.8f,
          widthPx = 320,
          loadImages = false,
        ),
      ),
    )
    val drawn = result.drawn()
    assertEquals(320, drawn.widthPx, "Unexpected sub-1x snapshot width")
    assertTrue(drawn.heightPx >= 100, "Expected sub-1x snapshot height >= 100, got ${drawn.heightPx}")
    val pixels = IntArray(drawn.widthPx * drawn.heightPx)
    drawn.image.readPixels(pixels)
    val centerRow = (drawn.heightPx / 2) * drawn.widthPx
    val centerPixel = pixels[centerRow + (drawn.widthPx / 2)]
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
        RenderTree.parseHtml("""<img src="https://example.com/slow.png" width="10" height="10">"""),
      ).tree
      val slowPage = WebDocument.build(slowTree)
      val fastPage = colorProbePage(widthPx = 200, heightPx = 100)

      val slowJob = async {
        slowPool.useRenderer { renderer ->
          renderer.loader.loads(slowPage, javaScriptRequested = false)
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
        val _ = snapshotResult.drawn()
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
      val snapshots = RecordedSnapshots(baseRenderer)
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
                renderer = snapshots,
                cache = cache,
                liveCoordinator = LiveWebCoordinator(),
                liveHost = UnsupportedLiveWebViewHost,
              )
            }
          }
        }
        val _ = awaitDrawn(snapshots, count = 1)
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
      val greenPng = solidPngBytes(REMOTE_IMAGE_SIDE_PX, REMOTE_IMAGE_ARGB)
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
      val snapshots = RecordedSnapshots(DesktopSnapshotRenderer(imagePool))
      library.snapshotRenderer = snapshots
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

          assertFalse(awaitDrawn(snapshots, count = 1).showsRemoteImage())

          runBlocking { imageLoading.allow(true) }
          assertTrue(awaitDrawn(snapshots, count = 2).showsRemoteImage())

          runBlocking { imageLoading.allow(false) }
          assertFalse(awaitDrawn(snapshots, count = 3).showsRemoteImage())
        }
      } finally {
        runBlocking { imagePool.close() }
      }
    }
  }

  private class RecordedSnapshots(private val renderer: SnapshotRenderer) : SnapshotRenderer {
    val results = CopyOnWriteArrayList<SnapshotResult>()

    override suspend fun render(request: SnapshotRequest): SnapshotResult =
      renderer.render(request).also { results += it }
  }

  @OptIn(ExperimentalTestApi::class)
  private fun ComposeUiTest.awaitDrawn(snapshots: RecordedSnapshots, count: Int): SnapshotBitmap {
    waitUntil(timeoutMillis = SNAPSHOT_REPORTS_FAILURE_WITHIN.inWholeMilliseconds) { snapshots.results.size >= count }
    return snapshots.results[count - 1].drawn()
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

  private fun SnapshotBitmap.showsRemoteImage(): Boolean {
    val pixels = image.toPixelMap()
    val imageColor = Color(REMOTE_IMAGE_ARGB)
    return (0 until widthPx).any { x -> (0 until heightPx).any { y -> pixels[x, y].nearWithAlpha(imageColor) } }
  }

  @Test
  fun clickingLinkInDesktopWebViewInvokesLinkTapWithoutNavigating() = runBlocking {
    val targetUrl = "https://tickets.harbour-ferries.example/night/crossing"
    val page = buildWebPageFromMarkdown(
      """<a href="$targetUrl" style="display:block;width:320px;height:120px;background:#0f0;">Buy ticket</a>""",
    )
    val tapped = CompletableDeferred<String>()
    val size = IntSize(400, 200)
    val viewport = DesktopViewport(size.width, size.height, density = 1f)
    val onLink = IntOffset(200, 100)
    productionGatePool.useRenderer { renderer ->
      renderer.configureViewport(viewport)
      assertTrue(
        renderer.loader.loadAndAwaitFinished(
          page = page,
          javaScriptRequested = false,
          timeout = LOAD_TIMEOUT,
          onLinkTap = { tapped.complete(it) },
        ),
        "Expected link document to finish loading",
      )
      assertNotNull(
        withTimeoutOrNull(LOAD_TIMEOUT) {
          do {
            val frame = renderer.capturePaint(viewport, size, LOAD_TIMEOUT, allowTransparentFallback = false)
            val pixel = frame?.bitmap?.toPixelMap()?.get(onLink.x, onLink.y)
          } while (pixel?.nearWithAlpha(Color.Green) != true)
        },
        "Expected the link to be painted before clicking it",
      )
      dispatchMouseClick(renderer, onLink)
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
    val snapshot =
      snapshotRenderer.render(SnapshotRequest(page = page, environment = env, javaScriptRequested = false)).drawn()
    val targets = snapshot.targets
    val rect = targets.links.firstOrNull { it.url == targetUrl }
    assertTrue(rect != null, "Expected snapshot to capture link rect for $targetUrl")
    assertEquals(targetUrl, targets.linkAt((rect.leftPx + rect.rightPx) / 2f, (rect.topPx + rect.bottomPx) / 2f))
    assertEquals(null, targets.linkAt(350f, snapshot.heightPx - 5f))
  }

  private suspend fun DesktopPageLoader.loads(page: WebPage, javaScriptRequested: Boolean): Boolean =
    loadAndAwaitFinished(page, javaScriptRequested, timeout = LOAD_TIMEOUT, onLinkTap = null)

  private fun SnapshotResult.drawn(): SnapshotBitmap =
    assertIs<SnapshotResult.Ready>(this, "Expected a snapshot, got $this").bitmap

  private suspend fun dispatchMouseClick(renderer: DesktopWebRenderer, at: IntOffset) =
    onWorkerThread {
      val devTools = checkNotNull(renderer.browser.devToolsClient) { "Expected DevTools client on live browser" }
      val press = buildJsonObject {
        put("type", "mousePressed")
        put("x", at.x)
        put("y", at.y)
        put("button", "left")
        put("clickCount", 1)
      }.toString()
      val release = buildJsonObject {
        put("type", "mouseReleased")
        put("x", at.x)
        put("y", at.y)
        put("button", "left")
        put("clickCount", 1)
      }.toString()
      devTools.executeDevToolsMethod("Input.dispatchMouseEvent", press)
      devTools.executeDevToolsMethod("Input.dispatchMouseEvent", release)
    }
}

private fun fixtureGreeting(name: String): String =
  RenderingFixtures.byName(name).card["data"]!!.jsonObject["first_mes"]!!.jsonPrimitive.content

private fun colorProbePage(widthPx: Int, heightPx: Int): WebPage {
  val html = """
    <div style="width:${widthPx}px;height:${heightPx}px;background:rgb(18,52,86);"></div>
    <style>html,body{margin:0;padding:0;background:rgb(18,52,86);}</style>
  """.trimIndent()
  return WebDocument.build(assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree)
}

private fun buildWebPageFromMarkdown(markdown: String): WebPage {
  val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown))
  return WebDocument.build(parsed.tree)
}

private suspend fun awaitProbeJson(renderer: DesktopWebRenderer, elementId: String): Map<String, String> {
  val text = renderer.devTools.evaluateIdempotentString(
    expression = probeReadyExpression(elementId),
    limit = LOAD_TIMEOUT,
    awaitPromise = true,
  )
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
