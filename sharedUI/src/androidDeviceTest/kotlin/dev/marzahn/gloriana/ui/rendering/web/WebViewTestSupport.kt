package dev.marzahn.gloriana.ui.rendering.web

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.images.imagesModule
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.androidGlorianaDatabase
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val POLL_INTERVAL: Duration = 50.milliseconds
private val LOAD_TIMEOUT: Duration = 15.seconds
private val VISUAL_STATE_TIMEOUT: Duration = 5.seconds
private const val VISUAL_STATE_REQUEST_ID = 1L
private const val LOAD_PROGRESS_COMPLETE = 100
private const val CARD_SCRIPTS_REQUIRED_API = 36
private const val TEST_WIDTH_PX = 720
private const val TEST_FONT_SIZE_CSS_PX = 16f
private const val TEST_LINK_COLOR_ARGB = 0xFF1A73E8.toInt()
private const val TRAP_BACKLOG = 8
private const val TRAP_JOIN_TIMEOUT_MS = 1_000L

private class InMemoryDeviceProbeResultStore : ProbeResultStore {
  private val results = HashMap<String, Boolean>()

  override fun readCachedResult(version: String): Boolean? = results[version]

  override fun writeResult(version: String, passed: Boolean) {
    results[version] = passed
  }
}

internal data class RecordedWebRequest(
  val url: String,
  val statusCode: Int,
)

internal class RecordingWebViewClient(
  private val delegate: WebViewClient,
) : WebViewClient() {
  private val recorded = CopyOnWriteArrayList<RecordedWebRequest>()

  val requests: List<RecordedWebRequest> get() = recorded.toList()

  fun servedUrls(): List<String> =
    recorded.filter { it.statusCode == WebAssetResponder.STATUS_OK }.map { it.url }

  override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
    delegate.shouldOverrideUrlLoading(view, request)

  override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
    val response = delegate.shouldInterceptRequest(view, request)
    recorded += RecordedWebRequest(
      url = request.url.toString(),
      statusCode = response?.statusCode ?: -1,
    )
    return response
  }

  override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
    delegate.onPageStarted(view, url, favicon)
  }

  override fun onPageFinished(view: WebView, url: String?) {
    delegate.onPageFinished(view, url)
  }

  override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
    delegate.onReceivedError(view, request, error)
  }

  override fun onReceivedHttpError(
    view: WebView,
    request: WebResourceRequest,
    errorResponse: WebResourceResponse,
  ) {
    delegate.onReceivedHttpError(view, request, errorResponse)
  }

  override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
    delegate.onRenderProcessGone(view, detail)
}

internal suspend fun <R> AndroidWebRenderer.withRecordedRequests(
  block: suspend (RecordingWebViewClient) -> R,
): R {
  val original = withContext(Dispatchers.Main.immediate) { webView.webViewClient }
  val recorder = RecordingWebViewClient(original)
  withContext(Dispatchers.Main.immediate) { webView.webViewClient = recorder }
  return try {
    block(recorder)
  } finally {
    withContext(NonCancellable + Dispatchers.Main.immediate) { webView.webViewClient = original }
  }
}

internal class LiveWebViewEnvironment(
  val context: Context,
  val gate: AndroidJavaScriptGate,
  val pool: WebRendererPool<AndroidWebRenderer>,
  private val database: GlorianaDatabase,
  private val closeKoin: () -> Unit,
) {
  suspend fun cardScriptsAllowed(): Boolean {
    val allowed = gate.evaluate().isAllowed
    if (Build.VERSION.SDK_INT >= CARD_SCRIPTS_REQUIRED_API) {
      assertTrue(allowed, "The API $CARD_SCRIPTS_REQUIRED_API+ test target must run a card's scripts")
    }
    return allowed
  }

  suspend fun assumeCardScriptsAllowed() =
    assumeTrue("Installed WebView did not pass the script gate", cardScriptsAllowed())

  suspend fun close() {
    pool.close()
    closeKoin()
    database.close()
  }

  companion object {
    suspend fun create(): LiveWebViewEnvironment {
      val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
      val database = androidGlorianaDatabase(context, context.filesDir.toPath())
      val settings = LibrarySettings(database, UpdatedAtClock())
      val koinApp = koinApplication {
        modules(
          module { single { settings } },
          imagesModule,
        )
      }
      koinApp.koin.get<ImageLoading>().allow(true)
      val imageFetcher = koinApp.koin.get<ImageFetcher>()
      val gate = AndroidJavaScriptGate(
        context = context,
        probeResultStore = InMemoryDeviceProbeResultStore(),
      )
      val pool = androidWebViewPool(
        context = context,
        imageFetcher = imageFetcher,
        gate = gate,
      )
      return LiveWebViewEnvironment(
        context = context,
        gate = gate,
        pool = pool,
        database = database,
        closeKoin = koinApp::close,
      )
    }
  }
}

internal suspend fun withLiveWebViewEnvironment(
  block: suspend (LiveWebViewEnvironment) -> Unit,
) {
  val env = LiveWebViewEnvironment.create()
  try {
    block(env)
  } finally {
    env.close()
  }
}

internal fun fixtureGreeting(name: String): String {
  val fixture = RenderingFixtures.byName(name)
  val data = fixture.card["data"]?.jsonObject ?: error("Missing data object in fixture $name")
  return data["first_mes"]?.jsonPrimitive?.content ?: error("Missing first_mes in fixture $name")
}

internal fun loadTestResource(path: String): String = checkNotNull(
  LiveWebViewEnvironment::class.java.getResourceAsStream(path),
) { "Missing test resource: $path" }.bufferedReader().use { it.readText() }

internal fun buildWebPageFromMarkdown(markdown: String, headStyle: String = ""): WebPage {
  val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(markdown))
  assertEquals(Tier.Web, rendered.tier)
  return WebDocument.build(rendered.tree, headStyle)
}

internal fun testSnapshotEnvironment(): SnapshotEnvironment = SnapshotEnvironment(
  theme = testSnapshotTheme(dark = false, linkColorArgb = TEST_LINK_COLOR_ARGB),
  fontSizeCssPx = TEST_FONT_SIZE_CSS_PX,
  density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density,
  widthPx = TEST_WIDTH_PX,
  loadImages = false,
)

internal suspend fun WebView.evaluateJs(script: String): String? = withContext(Dispatchers.Main.immediate) {
  withTimeout(VISUAL_STATE_TIMEOUT) {
    suspendCancellableCoroutine { continuation ->
      evaluateJavascript(script) { value ->
        if (continuation.isActive) continuation.resume(value)
      }
    }
  }
}

internal suspend fun WebView.awaitVisualState() {
  withContext(Dispatchers.Main.immediate) {
    withTimeout(VISUAL_STATE_TIMEOUT) {
      suspendCancellableCoroutine { continuation ->
        postVisualStateCallback(
          VISUAL_STATE_REQUEST_ID,
          object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
              if (continuation.isActive) continuation.resume(Unit)
            }
          },
        )
      }
    }
  }
}

internal val WebView.isDocumentLoaded: Boolean
  get() = url == WebDocument.DOCUMENT_URL && progress == LOAD_PROGRESS_COMPLETE

internal suspend fun WebView.awaitLoadSettled(jsEnabled: Boolean) {
  withTimeout(LOAD_TIMEOUT) {
    while (true) {
      if (withContext(Dispatchers.Main.immediate) { isDocumentLoaded }) break
      delay(POLL_INTERVAL)
    }
    if (jsEnabled) {
      while (evaluateJs("document.readyState") != "\"complete\"") {
        delay(POLL_INTERVAL)
      }
      while (evaluateJs("document.fonts ? document.fonts.status : 'loaded'") != "\"loaded\"") {
        delay(POLL_INTERVAL)
      }
    }
  }
}

internal suspend fun WebView.awaitNonPendingJsonText(elementId: String): Map<String, String> =
  withTimeout(LOAD_TIMEOUT) {
    val script = "document.getElementById('$elementId')?.textContent ?? null"
    var parsed: Map<String, String>? = null
    while (parsed == null) {
      val decoded = decodeJsString(evaluateJs(script))
      if (decoded != null && decoded != "pending") {
        val obj = Json.parseToJsonElement(decoded).jsonObject
        parsed = obj.mapValues { (_, value) -> value.jsonPrimitive.content }
      } else {
        delay(POLL_INTERVAL)
      }
    }
    parsed
  }

internal fun decodeJsString(raw: String?): String? {
  val trimmed = raw?.trim().orEmpty()
  if (trimmed.isEmpty() || trimmed == "null") return null
  return Json.decodeFromString<String>(trimmed)
}

internal class LoopbackConnectionTrap : Closeable {
  private val server = ServerSocket(0, TRAP_BACKLOG, InetAddress.getLoopbackAddress())
  private val accepted = AtomicInteger(0)
  private val listener = thread(isDaemon = true, name = "loopback-trap") {
    try {
      while (true) {
        val socket = server.accept()
        accepted.incrementAndGet()
        runCatching { socket.close() }
      }
    } catch (cause: SocketException) {
      if (!server.isClosed) throw cause
    }
  }

  val port: Int get() = server.localPort
  val connectionCount: Int get() = accepted.get()

  override fun close() {
    runCatching { server.close() }
    listener.join(TRAP_JOIN_TIMEOUT_MS)
  }
}
