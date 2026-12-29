package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.cef.browser.CefBrowser
import java.lang.reflect.Proxy
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class DesktopWebRendererTest {
  @Test
  fun resetLoadsAboutBlankAndPoolReleaseDestroysRendererWhenClearOverrideFails() = runTest {
    val loadedUrls = mutableListOf<String>()
    var browserClosed = false
    var clientDisposed = false
    val loadSignals = DesktopLoadSignals()
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      browser = fakeCefBrowser(
        onLoadUrl = { url ->
          loadedUrls += url
          loadSignals.onLoadEnd(url)
        },
        onClose = { browserClosed = true },
      ),
      onDisposeClient = { clientDisposed = true },
    ) { method, _ ->
      when (method) {
        "Emulation.clearDeviceMetricsOverride" ->
          CompletableFuture.failedFuture(IllegalStateException("clear override failed"))
        "Runtime.evaluate" -> CompletableFuture.completedFuture("""{"result":{"value":"ok"}}""")
        else -> CompletableFuture.completedFuture("{}")
      }
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val acquired = pool.acquire()
    acquired.captureSnapshot(
      DesktopViewport(logicalWidth = 100, logicalHeight = 100, density = 1f),
      SnapshotPart(offsetYPx = 0, heightPx = 100),
      timeout = 5.seconds,
    )

    val failure = assertFailsWith<IllegalStateException> {
      pool.release(acquired)
    }
    assertEquals("clear override failed", failure.message)
    assertEquals(listOf(DesktopJcefConfig.ABOUT_BLANK), loadedUrls)
    assertTrue(browserClosed)
    assertTrue(clientDisposed)
  }

  @Test
  fun resetSuppressesBlankLoadFailureWhenClearOverrideAlsoFails() = runTest {
    val renderer = fakeDesktopWebRenderer(
      browser = fakeCefBrowser(onLoadUrl = { throw IllegalStateException("blank load failed") }),
    ) { method, _ ->
      when (method) {
        "Emulation.clearDeviceMetricsOverride" ->
          CompletableFuture.failedFuture(IllegalStateException("clear override failed"))
        "Runtime.evaluate" -> CompletableFuture.completedFuture("""{"result":{"value":"ok"}}""")
        else -> CompletableFuture.completedFuture("{}")
      }
    }
    try {
      renderer.captureSnapshot(
        DesktopViewport(logicalWidth = 100, logicalHeight = 100, density = 1f),
        SnapshotPart(offsetYPx = 0, heightPx = 100),
        timeout = 5.seconds,
      )
      val failure = assertFailsWith<IllegalStateException> {
        renderer.reset()
      }
      assertEquals("clear override failed", failure.message)
      val suppressed = failure.suppressedExceptions.single()
      assertEquals("blank load failed", suppressed.message)
    } finally {
      renderer.destroy()
    }
  }
}

internal fun fakeCefBrowser(onLoadUrl: (String) -> Unit = {}, onClose: () -> Unit = {}): CefBrowser =
  Proxy.newProxyInstance(
    CefBrowser::class.java.classLoader,
    arrayOf(CefBrowser::class.java),
  ) { proxy, method, args ->
    when (method.name) {
      "loadURL" -> {
        onLoadUrl(args?.get(0) as String)
        null
      }
      "close" -> {
        onClose()
        null
      }
      "equals" -> proxy === args?.get(0)
      "hashCode" -> System.identityHashCode(proxy)
      "toString" -> "FakeCefBrowser"
      else -> when (method.returnType) {
        java.lang.Boolean.TYPE -> false
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Double.TYPE -> 0.0
        java.lang.Float.TYPE -> 0f
        else -> null
      }
    }
  } as CefBrowser

internal fun fakeDesktopWebRenderer(
  loadSignals: DesktopLoadSignals = DesktopLoadSignals(),
  livePageAnswerLimit: Duration = LIVE_PAGE_ANSWER_LIMIT,
  browser: CefBrowser = fakeCefBrowser(),
  onDisposeClient: () -> Unit = {},
  executeDevToolsMethod: (String, String?) -> CompletableFuture<String>?,
): DesktopWebRenderer {
  val session = DesktopBrowserSession(onDisposeClient, CoroutineScope(SupervisorJob())) { browser }
  return DesktopWebRenderer(
    session = session,
    loader = DesktopPageLoader(session.open(),DesktopRequestState(), loadSignals) {
      JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
    },
    renderHandler = DesktopOsrRenderHandler(),
    devTools = DesktopDevTools(livePageAnswerLimit) { executeDevToolsMethod(it.method, it.params) },
    blankPageLoadLimit = 5.seconds,
  )
}
