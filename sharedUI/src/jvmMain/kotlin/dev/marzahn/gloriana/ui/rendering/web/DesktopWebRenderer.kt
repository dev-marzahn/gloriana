package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveViewportSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.cef.browser.CefBrowser
import org.jetbrains.skia.Image
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val RESET_TIMEOUT: Duration = 2.seconds
private val PAINT_RETRY_INTERVAL: Duration = 500.milliseconds
private const val TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS = """{"color":{"r":0,"g":0,"b":0,"a":0}}"""
private const val AWAIT_IMAGES_DECODED_SCRIPT =
  "Promise.all(Array.from(document.images).map(i => i.decode().catch(() => {}))).then(() => 'ok')"

class DesktopWebRenderer internal constructor(
  private val disposeClient: () -> Unit,
  internal val browser: CefBrowser,
  private val requestState: DesktopRequestState,
  internal val renderHandler: DesktopOsrRenderHandler,
  private val loadSignals: DesktopLoadSignals,
  private val fetchScope: CoroutineScope,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
  internal val devToolsTimeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  private val resetTimeout: Duration = RESET_TIMEOUT,
  private val decoding: CoroutineDispatcher = Dispatchers.IO,
  internal val executeDevToolsMethod: (String, String?) -> CompletableFuture<String>? = { method, params ->
    browser.devToolsClient?.executeDevToolsMethod(method, params)
  },
) : WebRenderer, LiveViewportSurface {
  @Volatile private var jsEnabled: Boolean = false
  @Volatile private var hasDeviceMetricsOverride: Boolean = false

  override val javaScriptEnabled: Boolean
    get() = jsEnabled

  override suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    val allowJs = javaScriptRequested && evaluateJavaScript().allowsJavaScript(requested = true)
    applyLoad(page, allowJs, onLinkTap)
  }

  internal suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)?,
  ): Boolean {
    val allowJs = javaScriptRequested && evaluateJavaScript().allowsJavaScript(requested = true)
    val done = loadSignals.armLoadWait(WebDocument.DOCUMENT_URL)
    return try {
      applyLoad(page, allowJs, onLinkTap)
      withTimeoutOrNull(timeout) { done.await() } == true
    } finally {
      loadSignals.clearLoadWait()
    }
  }

  override suspend fun evaluate(script: String): String? = evaluateStringOnceOrNull(script)

  override fun configureViewport(logicalWidth: Int, logicalHeight: Int, density: Float) {
    renderHandler.configureViewport(logicalWidth, logicalHeight, density)
    browser.notifyScreenInfoChanged()
    browser.wasResized(logicalWidth.coerceAtLeast(1), logicalHeight.coerceAtLeast(1))
  }

  override fun invalidate() {
    browser.invalidate()
  }

  internal suspend fun captureSnapshot(
    logicalWidth: Int,
    logicalHeight: Int,
    density: Float,
    timeout: Duration,
  ): PaintedFrame? {
    configureViewport(logicalWidth, logicalHeight, density)
    val metricsParams = buildJsonObject {
      put("width", logicalWidth.coerceAtLeast(1))
      put("height", logicalHeight.coerceAtLeast(1))
      put("deviceScaleFactor", density.toDouble())
      put("mobile", false)
    }.toString()
    val attemptTimeout = minOf(timeout, DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT)
    hasDeviceMetricsOverride = true
    executeIdempotentDevToolsCall(
      call = IdempotentDevToolsCall("Emulation.setDeviceMetricsOverride", metricsParams),
      attemptTimeout = attemptTimeout,
    )
    executeIdempotentDevToolsCall(
      call = IdempotentDevToolsCall(
        "Emulation.setDefaultBackgroundColorOverride",
        TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS,
      ),
      attemptTimeout = attemptTimeout,
    )
    val imagesDecoded = evaluateIdempotentString(
      AWAIT_IMAGES_DECODED_SCRIPT,
      attemptTimeout = attemptTimeout,
      awaitPromise = true,
    )
    if (imagesDecoded == null) {
      return null
    }
    val screenshotParams = buildJsonObject {
      put("format", "png")
      put("captureBeyondViewport", true)
      put(
        "clip",
        buildJsonObject {
          put("x", 0)
          put("y", 0)
          put("width", logicalWidth.coerceAtLeast(1))
          put("height", logicalHeight.coerceAtLeast(1))
          put("scale", 1.0)
        },
      )
    }.toString()
    val raw = executeIdempotentDevToolsCall(
      call = IdempotentDevToolsCall("Page.captureScreenshot", screenshotParams),
      attemptTimeout = attemptTimeout,
    )
    return DesktopJcefConfig.parseScreenshotPng(raw)?.let { bytes ->
      withContext(decoding) { decodePngFrame(bytes) }
    }
  }

  internal fun setLiveFrameSink(sink: ((RawPaintFrame) -> Unit)?) {
    renderHandler.setLiveFrameSink(sink)
  }

  @Suppress("TooGenericExceptionCaught")
  override suspend fun reset() {
    requestState.activePage = null
    requestState.allowJavaScript = false
    requestState.onLinkTap = null
    jsEnabled = false
    renderHandler.clearPaintWait()
    renderHandler.setLiveFrameSink(null)
    val hadOverride = hasDeviceMetricsOverride
    hasDeviceMetricsOverride = false
    if (hadOverride) {
      try {
        executeIdempotentDevToolsCall(
          call = IdempotentDevToolsCall("Emulation.clearDeviceMetricsOverride"),
          attemptTimeout = resetTimeout,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (clearFailure: Exception) {
        failingAs({ loadFailure -> clearFailure.addSuppressed(loadFailure) }) {
          loadAboutBlank()
        }
        throw clearFailure
      }
    }
    loadAboutBlank()
  }

  override suspend fun destroy() {
    requestState.activePage = null
    requestState.allowJavaScript = false
    requestState.onLinkTap = null
    jsEnabled = false
    renderHandler.clearPaintWait()
    renderHandler.setLiveFrameSink(null)
    loadSignals.clearLoadWait()
    fetchScope.cancel()
    browser.close(true)
    disposeClient()
  }

  private fun applyLoad(page: WebPage, allowJs: Boolean, onLinkTap: ((String) -> Unit)?) {
    jsEnabled = allowJs
    requestState.allowJavaScript = allowJs
    requestState.activePage = page
    requestState.onLinkTap = onLinkTap
    browser.loadURL(WebDocument.DOCUMENT_URL)
  }

  private suspend fun loadAboutBlank() {
    val done = loadSignals.armLoadWait(DesktopJcefConfig.ABOUT_BLANK)
    try {
      browser.stopLoad()
      browser.loadURL(DesktopJcefConfig.ABOUT_BLANK)
      withTimeoutOrNull(resetTimeout) { done.await() }
    } finally {
      loadSignals.clearLoadWait()
    }
  }
}

private fun decodePngFrame(pngBytes: ByteArray): PaintedFrame? = try {
  Image.makeFromEncoded(pngBytes).use { image ->
    if (image.width <= 0 || image.height <= 0) {
      null
    } else {
      PaintedFrame(
        bitmap = image.toComposeImageBitmap(),
        widthPx = image.width,
        heightPx = image.height,
      )
    }
  }
} catch (_: IllegalArgumentException) {
  null
}

internal suspend fun DesktopWebRenderer.measureContentHeightCss(): Int {
  val raw = executeIdempotentDevToolsCall(IdempotentDevToolsCall("Page.getLayoutMetrics"))
  return DesktopJcefConfig.parseLayoutMetricsHeightCss(raw)
}

internal suspend fun DesktopWebRenderer.capturePaint(
  logicalWidth: Int,
  logicalHeight: Int,
  density: Float,
  expectedWidthPx: Int,
  expectedHeightPx: Int,
  timeout: Duration,
  allowTransparentFallback: Boolean = true,
): PaintedFrame? = awaitTargetPaint(
  renderHandler = renderHandler,
  expectedWidthPx = expectedWidthPx,
  expectedHeightPx = expectedHeightPx,
  maxWidthPx = maxOf(expectedWidthPx, expectedOsrSizePx(logicalWidth, density)),
  maxHeightPx = maxOf(expectedHeightPx, expectedOsrSizePx(logicalHeight, density)),
  timeout = timeout,
  retryInterval = PAINT_RETRY_INTERVAL,
  allowTransparentFallback = allowTransparentFallback,
) {
  configureViewport(logicalWidth, logicalHeight, density)
  browser.invalidate()
}

internal suspend fun awaitTargetPaint(
  renderHandler: DesktopOsrRenderHandler,
  expectedWidthPx: Int,
  expectedHeightPx: Int,
  timeout: Duration,
  maxWidthPx: Int = expectedWidthPx,
  maxHeightPx: Int = expectedHeightPx,
  retryInterval: Duration = PAINT_RETRY_INTERVAL,
  allowTransparentFallback: Boolean = true,
  requestPaint: () -> Unit,
): PaintedFrame? {
  val paintWait = renderHandler.armPaintWait(expectedWidthPx, expectedHeightPx, maxWidthPx, maxHeightPx)
  return try {
    withTimeoutOrNull(timeout) {
      var frame: PaintedFrame? = null
      var transparentSettled = false
      while (frame == null) {
        requestPaint()
        frame = withTimeoutOrNull(retryInterval) { paintWait.await() }
        if (frame == null && allowTransparentFallback && renderHandler.hasTransparentFallback) {
          if (transparentSettled) {
            frame = renderHandler.takeTransparentFallback()
          } else {
            transparentSettled = true
          }
        }
      }
      frame
    } ?: if (allowTransparentFallback) renderHandler.takeTransparentFallback() else null
  } finally {
    renderHandler.clearPaintWait()
  }
}
