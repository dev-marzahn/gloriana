package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.LivePageSteps
import dev.marzahn.gloriana.ui.rendering.web.live.LiveReleasePolicy
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.runPooledLiveSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
    val client = FakeWebViewLoadClient().apply { markRenderProcessGone() }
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
    val client = FakeWebViewLoadClient().apply { markRenderProcessGone() }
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
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun aLiveSessionFailsOnceAndDiscardsItsRendererWhenTheProcessEndsAfterTheLoad() = runTest {
    val session = LiveSession(this)
    session.finishLoad()
    session.shown.complete(Unit)
    runCurrent()
    val live = LiveWebState.Active(javaScriptRunning = false)
    assertEquals(listOf(LiveWebState.Loading, live), session.states)

    session.client.markRenderProcessGone()
    runCurrent()

    assertEquals(listOf(LiveWebState.Loading, live, LiveWebState.Failed), session.states)
    session.assertDiscarded()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun aLiveSessionNeverGoesActiveWhenTheProcessEndsRightAfterTheLoad() = runTest {
    val session = LiveSession(this)
    session.shown.complete(Unit)
    session.finishLoad()
    session.client.markRenderProcessGone()
    runCurrent()

    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Failed), session.states)
    session.assertDiscarded()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun aLiveSessionNeverGoesActiveWhenTheProcessEndsAsThePageIsShown() = runTest {
    val session = LiveSession(this)
    session.finishLoad()
    runCurrent()
    session.shown.complete(Unit)
    session.client.markRenderProcessGone()
    runCurrent()

    assertEquals(listOf(LiveWebState.Loading, LiveWebState.Failed), session.states)
    session.assertDiscarded()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private inner class LiveSession(scope: TestScope) {
    val client = FakeWebViewLoadClient()
    val shown = CompletableDeferred<Unit>()
    val states = mutableListOf<LiveWebState>()
    private val renderer = FakeRenderer()
    private var onScreen: WebRenderer? = null
    private val pool = BoundedWebRendererPool(capacity = 1) { renderer }
    private val controller = WebViewLoadController(
      client = client,
      evaluateJavaScript = { JavaScriptGateDecision(JavaScriptGateStatus.Allowed) },
      mainDispatcher = StandardTestDispatcher(scope.testScheduler),
      applyLoad = { _, _, _ -> },
    )
    private val steps = object : LivePageSteps<WebRenderer> {
      override suspend fun loadAndAwait(renderer: WebRenderer) =
        controller.loadAndAwaitFinished(samplePage, javaScriptRequested = false, 5.seconds)

      override fun onReady(renderer: WebRenderer?) {
        onScreen = renderer
      }

      override suspend fun awaitShown(renderer: WebRenderer) = shown.await()

      override fun processOf(renderer: WebRenderer) = client.renderProcess
    }
    private val job = scope.launch {
      runPooledLiveSession(pool, dark = false, steps, LiveReleasePolicy.Discard) { states += it }
    }

    init {
      scope.runCurrent()
    }

    fun finishLoad() {
      client.onPageFinished?.invoke(WebDocument.DOCUMENT_URL)
    }

    fun assertDiscarded() {
      assertTrue(job.isCompleted)
      assertNull(onScreen)
      assertTrue(renderer.destroyed)
      assertFalse(renderer.wasReset)
    }
  }

  private class FakeRenderer : WebRenderer {
    var wasReset = false
    var destroyed = false
    override val javaScriptEnabled = false

    override suspend fun load(page: WebPage, javaScriptRequested: Boolean, onLinkTap: ((String) -> Unit)?) = Unit

    override suspend fun reset() {
      wasReset = true
    }

    override suspend fun destroy() {
      destroyed = true
    }
  }

  private class FakeWebViewLoadClient : WebViewLoadClient {
    override val renderProcess: CompletableJob = Job()
    override var onPageFinished: ((String?) -> Unit)? = null

    fun markRenderProcessGone() {
      renderProcess.complete()
    }
  }
}
