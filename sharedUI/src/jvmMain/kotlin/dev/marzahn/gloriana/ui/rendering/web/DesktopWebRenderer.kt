package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefDevToolsClient
import org.jetbrains.skia.Image
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val RESET_TIMEOUT: Duration = 2.seconds
private val PAINT_RETRY_INTERVAL: Duration = 500.milliseconds
private const val DEVTOOLS_TIMEOUT_MS: Long = 5_000L
private const val TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS = """{"color":{"r":0,"g":0,"b":0,"a":0}}"""
private const val CAPTURE_SCREENSHOT_PARAMS = """{"format":"png"}"""

class DesktopWebRenderer internal constructor(
  private val client: CefClient,
  internal val browser: CefBrowser,
  private val requestState: DesktopRequestState,
  private val renderHandler: DesktopOsrRenderHandler,
  private val loadSignals: DesktopLoadSignals,
  private val fetchScope: CoroutineScope,
  private val evaluateJavaScript: suspend () -> JavaScriptGateDecision,
) : WebRenderer {
  @Volatile private var jsEnabled: Boolean = false

  override val javaScriptEnabled: Boolean
    get() = jsEnabled

  override suspend fun load(
    page: WebPage,
    javaScriptRequested: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    val allowJs = resolveAllowJs(javaScriptRequested)
    applyLoad(page, allowJs, onLinkTap)
  }

  internal suspend fun loadAndAwaitFinished(
    page: WebPage,
    javaScriptRequested: Boolean,
    timeout: Duration,
    onLinkTap: ((String) -> Unit)?,
  ): Boolean {
    val allowJs = resolveAllowJs(javaScriptRequested)
    val done = loadSignals.armLoadWait(WebDocument.DOCUMENT_URL)
    return try {
      applyLoad(page, allowJs, onLinkTap)
      withTimeoutOrNull(timeout) { done.await() } == true
    } finally {
      loadSignals.clearLoadWait()
    }
  }

  internal fun configureViewport(logicalWidth: Int, logicalHeight: Int, density: Float) {
    renderHandler.configureViewport(logicalWidth, logicalHeight, density)
    browser.notifyScreenInfoChanged()
    browser.wasResized(logicalWidth.coerceAtLeast(1), logicalHeight.coerceAtLeast(1))
  }

  internal suspend fun measureContentHeightCss(): Int = withContext(Dispatchers.IO) {
    val raw = executeLayoutMetrics(browser)
    DesktopJcefConfig.parseLayoutMetricsHeightCss(raw)
  }

  internal suspend fun captureSnapshot(
    logicalWidth: Int,
    logicalHeight: Int,
    density: Float,
    timeout: Duration,
  ): PaintedFrame? {
    configureViewport(logicalWidth, logicalHeight, density)
    val timeoutMs = timeout.inWholeMilliseconds.coerceAtLeast(1L)
    val pngBytes = withContext(Dispatchers.IO) {
      executeCaptureScreenshot(browser, timeoutMs)
    } ?: return null
    return decodePngFrame(pngBytes)
  }

  internal suspend fun capturePaint(
    logicalWidth: Int,
    logicalHeight: Int,
    density: Float,
    expectedWidthPx: Int,
    expectedHeightPx: Int,
    timeout: Duration,
  ): PaintedFrame? = awaitTargetPaint(
    renderHandler = renderHandler,
    expectedWidthPx = expectedWidthPx,
    expectedHeightPx = expectedHeightPx,
    maxWidthPx = maxOf(expectedWidthPx, ceil(logicalWidth * density).toInt()),
    maxHeightPx = maxOf(expectedHeightPx, ceil(logicalHeight * density).toInt()),
    timeout = timeout,
    retryInterval = PAINT_RETRY_INTERVAL,
  ) {
    configureViewport(logicalWidth, logicalHeight, density)
    browser.invalidate()
  }

  internal fun setLiveFrameSink(sink: ((RawPaintFrame) -> Unit)?) {
    renderHandler.setLiveFrameSink(sink)
  }

  override suspend fun reset() {
    requestState.activePage = null
    requestState.allowJavaScript = false
    requestState.onLinkTap = null
    jsEnabled = false
    renderHandler.clearPaintWait()
    renderHandler.setLiveFrameSink(null)
    val done = loadSignals.armLoadWait(DesktopJcefConfig.ABOUT_BLANK)
    try {
      browser.stopLoad()
      browser.loadURL(DesktopJcefConfig.ABOUT_BLANK)
      withTimeoutOrNull(RESET_TIMEOUT) { done.await() }
    } finally {
      loadSignals.clearLoadWait()
    }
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
    client.dispose()
  }

  private suspend fun resolveAllowJs(javaScriptRequested: Boolean): Boolean =
    if (javaScriptRequested) {
      evaluateJavaScript().allowsJavaScript(requested = true)
    } else {
      false
    }

  private fun applyLoad(page: WebPage, allowJs: Boolean, onLinkTap: ((String) -> Unit)?) {
    jsEnabled = allowJs
    requestState.allowJavaScript = allowJs
    requestState.activePage = page
    requestState.onLinkTap = onLinkTap
    browser.loadURL(WebDocument.DOCUMENT_URL)
  }
}

@Suppress("TooGenericExceptionCaught")
private fun executeLayoutMetrics(browser: CefBrowser): String? = try {
  CefDevToolsClient(browser).use { devTools ->
    devTools.executeDevToolsMethod("Page.getLayoutMetrics").get(DEVTOOLS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
  }
} catch (_: Exception) {
  null
}

private fun executeCaptureScreenshot(browser: CefBrowser, timeoutMs: Long): ByteArray? = try {
  CefDevToolsClient(browser).use { devTools ->
    devTools.executeDevToolsMethod(
      "Emulation.setDefaultBackgroundColorOverride",
      TRANSPARENT_BACKGROUND_OVERRIDE_PARAMS,
    ).get(timeoutMs, TimeUnit.MILLISECONDS)
    val raw = devTools.executeDevToolsMethod(
      "Page.captureScreenshot",
      CAPTURE_SCREENSHOT_PARAMS,
    ).get(timeoutMs, TimeUnit.MILLISECONDS)
    DesktopJcefConfig.parseScreenshotPng(raw)
  }
} catch (_: ExecutionException) {
  null
} catch (_: TimeoutException) {
  null
} catch (_: InterruptedException) {
  Thread.currentThread().interrupt()
  null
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

internal suspend fun awaitTargetPaint(
  renderHandler: DesktopOsrRenderHandler,
  expectedWidthPx: Int,
  expectedHeightPx: Int,
  timeout: Duration,
  maxWidthPx: Int = expectedWidthPx,
  maxHeightPx: Int = expectedHeightPx,
  retryInterval: Duration = PAINT_RETRY_INTERVAL,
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
        if (frame == null && renderHandler.hasTransparentFallback) {
          if (transparentSettled) {
            frame = renderHandler.takeTransparentFallback()
          } else {
            transparentSettled = true
          }
        }
      }
      frame
    } ?: renderHandler.takeTransparentFallback()
  } finally {
    renderHandler.clearPaintWait()
  }
}
