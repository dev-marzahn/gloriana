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
import kotlin.time.Duration.Companion.milliseconds

class DesktopWebRendererTest {
  @Test
  fun resetLoadsAboutBlankAndPoolReleaseDestroysRendererWhenClearOverrideFails() = runTest {
    val loadedUrls = mutableListOf<String>()
    var browserClosed = false
    var clientDisposed = false
    val loadSignals = DesktopLoadSignals()
    val renderer = fakeDesktopWebRenderer(
      loadSignals = loadSignals,
      devToolsTimeout = 20.milliseconds,
      resetTimeout = 20.milliseconds,
      onLoadUrl = { url ->
        loadedUrls += url
        loadSignals.onLoadEnd(url)
      },
      onClose = { browserClosed = true },
      onDisposeClient = { clientDisposed = true },
    ) { method, _ ->
      when (method) {
        "Emulation.clearDeviceMetricsOverride" -> CompletableFuture()
        "Runtime.evaluate" -> CompletableFuture.completedFuture("""{"result":{"value":"ok"}}""")
        else -> CompletableFuture.completedFuture("{}")
      }
    }
    val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    val acquired = pool.acquire()
    acquired.captureSnapshot(logicalWidth = 100, logicalHeight = 100, density = 1f, timeout = 20.milliseconds)

    val failure = assertFailsWith<LostDevToolsResultException> {
      pool.release(acquired)
    }
    assertEquals("Emulation.clearDeviceMetricsOverride", failure.method)
    assertEquals(listOf(DesktopJcefConfig.ABOUT_BLANK), loadedUrls)
    assertTrue(browserClosed)
    assertTrue(clientDisposed)
  }

  @Test
  fun resetSuppressesBlankLoadFailureWhenClearOverrideAlsoFails() = runTest {
    val renderer = fakeDesktopWebRenderer(
      devToolsTimeout = 20.milliseconds,
      resetTimeout = 20.milliseconds,
      onLoadUrl = { throw IllegalStateException("blank load failed") },
    ) { method, _ ->
      when (method) {
        "Emulation.clearDeviceMetricsOverride" -> CompletableFuture()
        "Runtime.evaluate" -> CompletableFuture.completedFuture("""{"result":{"value":"ok"}}""")
        else -> CompletableFuture.completedFuture("{}")
      }
    }
    try {
      renderer.captureSnapshot(logicalWidth = 100, logicalHeight = 100, density = 1f, timeout = 20.milliseconds)
      val failure = assertFailsWith<LostDevToolsResultException> {
        renderer.reset()
      }
      assertEquals("Emulation.clearDeviceMetricsOverride", failure.method)
      val suppressed = failure.suppressedExceptions.single()
      assertEquals("blank load failed", suppressed.message)
    } finally {
      renderer.destroy()
    }
  }
}

internal fun fakeDesktopWebRenderer(
  loadSignals: DesktopLoadSignals = DesktopLoadSignals(),
  devToolsTimeout: Duration = 20.milliseconds,
  resetTimeout: Duration = 20.milliseconds,
  onLoadUrl: (String) -> Unit = {},
  onClose: () -> Unit = {},
  onDisposeClient: () -> Unit = {},
  executeDevToolsMethod: (String, String?) -> CompletableFuture<String>?,
): DesktopWebRenderer {
  val browser = Proxy.newProxyInstance(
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
  return DesktopWebRenderer(
    disposeClient = onDisposeClient,
    browser = browser,
    requestState = DesktopRequestState(),
    renderHandler = DesktopOsrRenderHandler(),
    loadSignals = loadSignals,
    fetchScope = CoroutineScope(SupervisorJob()),
    evaluateJavaScript = { JavaScriptGateDecision(JavaScriptGateStatus.Allowed) },
    devToolsTimeout = devToolsTimeout,
    resetTimeout = resetTimeout,
    executeDevToolsMethod = executeDevToolsMethod,
  )
}
