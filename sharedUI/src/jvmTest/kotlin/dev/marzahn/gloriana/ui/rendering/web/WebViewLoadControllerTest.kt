package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class WebViewLoadControllerTest {
  private val samplePage = WebPage("<html></html>", AllowedWebImages.Empty)

  @Test
  fun loadSkipsGateAndApplyWhenRenderProcessIsAlreadyGone() = runTest {
    val client = FakeWebViewLoadClient(renderProcessGone = true)
    var gateCalls = 0
    var applyCalls = 0
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = {
        gateCalls += 1
        JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
      },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> applyCalls += 1 },
    )

    controller.load(samplePage, javaScriptRequested = true, onLinkTap = null)

    assertEquals(0, gateCalls)
    assertEquals(0, applyCalls)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun loadSkipsApplyWhenRenderProcessDiesDuringJavaScriptGate() = runTest {
    val client = FakeWebViewLoadClient()
    val gate = CompletableDeferred<JavaScriptGateDecision>()
    var applyCalls = 0
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = { gate.await() },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> applyCalls += 1 },
    )

    val job = launch { controller.load(samplePage, javaScriptRequested = true, onLinkTap = null) }
    runCurrent()
    client.markRenderProcessGone()
    gate.complete(JavaScriptGateDecision(JavaScriptGateStatus.Allowed))
    job.join()

    assertEquals(0, applyCalls)
  }

  @Test
  fun loadAndAwaitFinishedReturnsFalseWithoutApplyingWhenAlreadyGone() = runTest {
    val client = FakeWebViewLoadClient(renderProcessGone = true)
    var gateCalls = 0
    var applyCalls = 0
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = {
        gateCalls += 1
        JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
      },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> applyCalls += 1 },
    )

    val loaded = controller.loadAndAwaitFinished(samplePage, javaScriptRequested = true, timeout = 5.seconds)

    assertFalse(loaded)
    assertEquals(0, gateCalls)
    assertEquals(0, applyCalls)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun loadAndAwaitFinishedReturnsFalseWithoutApplyingWhenRenderProcessDiesDuringGate() = runTest {
    val client = FakeWebViewLoadClient()
    val gate = CompletableDeferred<JavaScriptGateDecision>()
    var applyCalls = 0
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = { gate.await() },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> applyCalls += 1 },
    )

    val result = async {
      controller.loadAndAwaitFinished(samplePage, javaScriptRequested = true, timeout = 5.seconds)
    }
    runCurrent()
    client.markRenderProcessGone()
    gate.complete(JavaScriptGateDecision(JavaScriptGateStatus.Allowed))

    assertFalse(result.await())
    assertEquals(0, applyCalls)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun loadAndAwaitFinishedWakesWithFalseWhenRenderProcessDiesMidLoadAndClearsCallbacks() = runTest {
    val client = FakeWebViewLoadClient()
    var applyCalls = 0
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = { JavaScriptGateDecision(JavaScriptGateStatus.Allowed) },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> applyCalls += 1 },
    )

    val result = async {
      controller.loadAndAwaitFinished(samplePage, javaScriptRequested = false, timeout = 5.seconds)
    }
    runCurrent()
    assertEquals(1, applyCalls)
    client.markRenderProcessGone()

    assertFalse(result.await())
    assertNull(client.onPageFinished)
    assertNull(client.onRenderProcessGone)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun loadAndAwaitFinishedReturnsTrueWhenDocumentUrlFinishesAndClearsCallbacks() = runTest {
    val client = FakeWebViewLoadClient()
    val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = { JavaScriptGateDecision(JavaScriptGateStatus.Allowed) },
      mainDispatcher = StandardTestDispatcher(testScheduler),
      applyLoad = { _, _, _ -> },
    )

    val result = async {
      controller.loadAndAwaitFinished(samplePage, javaScriptRequested = false, timeout = 5.seconds)
    }
    runCurrent()
    client.onPageFinished?.invoke(WebDocument.DOCUMENT_URL)

    assertTrue(result.await())
    assertNull(client.onPageFinished)
    assertNull(client.onRenderProcessGone)
  }

  private class FakeWebViewLoadClient(
    override var renderProcessGone: Boolean = false,
  ) : WebViewLoadClient {
    override var onPageFinished: ((String?) -> Unit)? = null
    override var onRenderProcessGone: (() -> Unit)? = null

    fun markRenderProcessGone() {
      renderProcessGone = true
      onRenderProcessGone?.invoke()
    }
  }
}
