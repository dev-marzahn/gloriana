package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.testing.awaitThreadState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.cef.CefApp
import org.cef.CefSettings
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class DesktopJcefPolicyTest {
  @Test
  fun sandboxPolicyAllowsJavaScriptOnlyOnMacArm64PackagedAppInProcess() {
    val allowedByAppPath = DesktopSandboxPolicy.evaluate(
      osName = "Mac OS X",
      osArch = "aarch64",
      jpackageAppPath = "/Applications/Gloriana.app/Contents/MacOS/Gloriana",
      javaHome = "/Users/dev/jbr/Contents/Home",
      remoteEnabled = false,
    )
    assertTrue(allowedByAppPath.useOsSandbox)
    assertEquals(JavaScriptGateStatus.Allowed, allowedByAppPath.gateDecision.status)

    val allowedByJavaHome = DesktopSandboxPolicy.evaluate(
      osName = "Mac OS X",
      osArch = "arm64",
      jpackageAppPath = null,
      javaHome = "/Applications/Gloriana.app/Contents/runtime/Contents/Home",
      remoteEnabled = false,
    )
    assertTrue(allowedByJavaHome.useOsSandbox)
    assertEquals(JavaScriptGateStatus.Allowed, allowedByJavaHome.gateDecision.status)
  }

  @Test
  fun sandboxPolicyDisablesJavaScriptOnEveryNonSandboxedConfiguration() {
    val deniedCases = listOf(
      DesktopSandboxPolicy.evaluate(
        osName = "Mac OS X",
        osArch = "aarch64",
        jpackageAppPath = "/Applications/Gloriana.app/Contents/MacOS/Gloriana",
        javaHome = "/Applications/Gloriana.app/Contents/runtime/Contents/Home",
        remoteEnabled = true,
      ),
      DesktopSandboxPolicy.evaluate(
        osName = "Mac OS X",
        osArch = "aarch64",
        jpackageAppPath = null,
        javaHome = "/Users/dev/.gradle/gloriana-jbr/jbr/Contents/Home",
        remoteEnabled = false,
      ),
      DesktopSandboxPolicy.evaluate(
        osName = "Mac OS X",
        osArch = "x86_64",
        jpackageAppPath = "/Applications/Gloriana.app/Contents/MacOS/Gloriana",
        javaHome = "/Applications/Gloriana.app/Contents/runtime/Contents/Home",
        remoteEnabled = false,
      ),
      DesktopSandboxPolicy.evaluate(
        osName = "Windows 11",
        osArch = "amd64",
        jpackageAppPath = "C:\\Program Files\\Gloriana\\Gloriana.exe",
        javaHome = "C:\\Program Files\\Gloriana\\runtime",
        remoteEnabled = false,
      ),
      DesktopSandboxPolicy.evaluate(
        osName = "Linux",
        osArch = "amd64",
        jpackageAppPath = "/opt/gloriana/bin/Gloriana",
        javaHome = "/opt/gloriana/lib/runtime",
        remoteEnabled = false,
      ),
    )
    deniedCases.forEach { decision ->
      assertFalse(decision.useOsSandbox)
      assertEquals(JavaScriptGateStatus.UnsupportedFeatures, decision.gateDecision.status)
      assertFalse(decision.gateDecision.allowsJavaScript(requested = true))
    }
  }

  @Test
  fun desktopJavaScriptGateDelegatesToPolicyDecision() = runTest {
    val decision = DesktopSandboxPolicy.evaluate(
      osName = "Linux",
      osArch = "amd64",
      jpackageAppPath = null,
      javaHome = "/usr/lib/jbr",
      remoteEnabled = false,
    )
    val gate = DesktopJavaScriptGate(decision)
    assertEquals(JavaScriptGateStatus.UnsupportedFeatures, gate.evaluate().status)
  }

  @Test
  fun chromiumArgsIncludeDeadProxyWebRtcAndNoBackgroundFlags() {
    assertEquals(3, DesktopJcefConfig.DESKTOP_POOL_CAPACITY)
    val args = DesktopJcefConfig.ChromiumArgs
    assertTrue(args.contains("--proxy-server=http://${DesktopJcefConfig.DEAD_LOCAL_PROXY}"))
    assertTrue(args.contains("--force-webrtc-ip-handling-policy=disable_non_proxied_udp"))
    assertTrue(args.contains("--disable-background-networking"))
    assertTrue(args.contains("--disable-component-update"))
  }

  @Test
  fun documentHeadersCarryNosniffAndToggleScriptPolicy() {
    val jsOffHeaders = DesktopDocumentPolicy.documentHeaders(allowJavaScript = false)
    assertEquals(ImageFetcher.ResponseHeaders["X-Content-Type-Options"], jsOffHeaders["X-Content-Type-Options"])
    assertEquals("off", jsOffHeaders["X-DNS-Prefetch-Control"])
    val jsOffCsp = requireNotNull(jsOffHeaders["Content-Security-Policy"])
    assertTrue(jsOffCsp.contains("script-src 'none'"))
    assertTrue(jsOffCsp.contains("sandbox;"))
    assertFalse(jsOffCsp.contains("allow-scripts"))

    val jsOnHeaders = DesktopDocumentPolicy.documentHeaders(allowJavaScript = true)
    assertEquals(ImageFetcher.ResponseHeaders["X-Content-Type-Options"], jsOnHeaders["X-Content-Type-Options"])
    val jsOnCsp = requireNotNull(jsOnHeaders["Content-Security-Policy"])
    assertTrue(jsOnCsp.contains("sandbox allow-scripts"))
    assertTrue(jsOnCsp.contains("script-src 'unsafe-inline'"))
  }

  @Test
  fun prepareDocumentHtmlInjectsStartScriptOnlyWhenJavaScriptIsAllowed() {
    val raw = "<!DOCTYPE html><html><head><style>body{}</style></head><body><script>1</script></body></html>"
    assertEquals(raw, DesktopDocumentPolicy.prepareDocumentHtml(raw, allowJavaScript = false))

    val prepared = DesktopDocumentPolicy.prepareDocumentHtml(raw, allowJavaScript = true)
    val startIndex = prepared.indexOf(WebDocument.StartScript)
    val bodyScriptIndex = prepared.indexOf("<script>1</script>")
    assertTrue(startIndex > 0)
    assertTrue(startIndex < bodyScriptIndex)
  }

  @Test
  fun navigationPolicyAllowsOnlyProgrammaticDocumentAndAboutBlank() {
    assertTrue(DesktopJcefConfig.isAllowedNavigation(WebDocument.DOCUMENT_URL, isUserGesture = false))
    assertTrue(DesktopJcefConfig.isAllowedNavigation(DesktopJcefConfig.ABOUT_BLANK, isUserGesture = false))
    assertFalse(DesktopJcefConfig.isAllowedNavigation(WebDocument.DOCUMENT_URL, isUserGesture = true))
    assertFalse(DesktopJcefConfig.isAllowedNavigation("https://example.invalid/", isUserGesture = false))
    assertFalse(DesktopJcefConfig.isAllowedNavigation("https://example.invalid/", isUserGesture = true))
    assertFalse(DesktopJcefConfig.isAllowedNavigation("file:///etc/passwd", isUserGesture = false))
  }

  @Test
  fun beforeBrowsePassesOnlyMainFrameUserGestureHttpLinksOutWithoutNavigating() {
    val tapped = mutableListOf<String>()

    assertFalse(
      DesktopJcefConfig.handleBeforeBrowse(
        url = WebDocument.DOCUMENT_URL,
        isMainFrame = true,
        isUserGesture = false,
        onLinkTap = tapped::add,
      ),
    )
    assertEquals(emptyList(), tapped)

    assertTrue(
      DesktopJcefConfig.handleBeforeBrowse(
        url = "https://example.com/path?a=1",
        isMainFrame = true,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertEquals(listOf("https://example.com/path?a=1"), tapped)

    assertTrue(
      DesktopJcefConfig.handleBeforeBrowse(
        url = "https://example.com/script-nav",
        isMainFrame = true,
        isUserGesture = false,
        onLinkTap = tapped::add,
      ),
    )
    assertTrue(
      DesktopJcefConfig.handleBeforeBrowse(
        url = "https://example.com/subframe",
        isMainFrame = false,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertTrue(
      DesktopJcefConfig.handleBeforeBrowse(
        url = "file:///etc/passwd",
        isMainFrame = true,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertTrue(
      DesktopJcefConfig.handleBeforeBrowse(
        url = "javascript:alert(1)",
        isMainFrame = true,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertEquals(listOf("https://example.com/path?a=1"), tapped)
  }

  @Test
  fun openUrlFromTabAlwaysBlocksAndForwardsOnlyMainFrameUserGestureHttpLinks() {
    val tapped = mutableListOf<String>()

    assertTrue(
      DesktopJcefConfig.handleOpenUrlFromTab(
        targetUrl = "http://example.org/new-tab",
        isMainFrame = true,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertTrue(
      DesktopJcefConfig.handleOpenUrlFromTab(
        targetUrl = "mailto:test@example.org",
        isMainFrame = true,
        isUserGesture = true,
        onLinkTap = tapped::add,
      ),
    )
    assertTrue(
      DesktopJcefConfig.handleOpenUrlFromTab(
        targetUrl = "https://example.org/no-gesture",
        isMainFrame = true,
        isUserGesture = false,
        onLinkTap = tapped::add,
      ),
    )
    assertEquals(listOf("http://example.org/new-tab"), tapped)
  }

  @Test
  fun parseLayoutMetricsHeightCssReadsCssContentSizeAndHandlesInvalidInput() {
    assertEquals(
      245,
      DesktopJcefConfig.parseLayoutMetricsHeightCss("""{"cssContentSize":{"width":400,"height":244.2}}"""),
    )
    assertEquals(
      180,
      DesktopJcefConfig.parseLayoutMetricsHeightCss("""{"contentSize":{"width":400,"height":180}}"""),
    )
    assertEquals(0, DesktopJcefConfig.parseLayoutMetricsHeightCss("not-json"))
    assertEquals(0, DesktopJcefConfig.parseLayoutMetricsHeightCss(null))
  }

  @Test
  fun parseScreenshotPngDecodesValidBase64AndRejectsInvalidInput() {
    val decoded = assertNotNull(DesktopJcefConfig.parseScreenshotPng("""{"data":"AQID"}"""))
    assertEquals(listOf<Byte>(1, 2, 3), decoded.toList())
    assertNull(DesktopJcefConfig.parseScreenshotPng("""{"data":""}"""))
    assertNull(DesktopJcefConfig.parseScreenshotPng("""{"data":"%%%not-base64%%%"}"""))
    assertNull(DesktopJcefConfig.parseScreenshotPng("not-json"))
    assertNull(DesktopJcefConfig.parseScreenshotPng(null))
  }

  @Test
  fun awaitTargetPaintRetriesAfterUndersizedFirstPaint() = runTest {
    val handler = DesktopOsrRenderHandler()
    var requests = 0
    val frame = awaitTargetPaint(
      renderHandler = handler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 200.milliseconds,
      retryInterval = 20.milliseconds,
    ) {
      requests++
      if (requests == 1) {
        handler.onPaint(null, false, null, solidBgraBuffer(100, 50), 100, 50)
      } else {
        handler.onPaint(null, false, null, solidBgraBuffer(200, 100), 200, 100)
      }
    }
    val ready = assertNotNull(frame)
    assertEquals(2, requests)
    assertEquals(200, ready.widthPx)
    assertEquals(100, ready.heightPx)
  }

  @Test
  fun awaitTargetPaintReturnsNullWhenOnlyUndersizedFramesArrive() = runTest {
    val handler = DesktopOsrRenderHandler()
    var requests = 0
    val frame = awaitTargetPaint(
      renderHandler = handler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 60.milliseconds,
      retryInterval = 20.milliseconds,
    ) {
      requests++
      handler.onPaint(null, false, null, solidBgraBuffer(100, 50), 100, 50)
    }
    assertNull(frame)
    assertTrue(requests >= 2)
  }

  @Test
  fun awaitTargetPaintRetriesAfterOversizedStaleFirstPaint() = runTest {
    val handler = DesktopOsrRenderHandler()
    var requests = 0
    val frame = awaitTargetPaint(
      renderHandler = handler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 200.milliseconds,
      retryInterval = 20.milliseconds,
    ) {
      requests++
      if (requests == 1) {
        handler.onPaint(null, false, null, solidBgraBuffer(640, 120), 640, 120)
      } else {
        handler.onPaint(null, false, null, solidBgraBuffer(200, 100), 200, 100)
      }
    }
    val ready = assertNotNull(frame)
    assertEquals(2, requests)
    assertEquals(200, ready.widthPx)
    assertEquals(100, ready.heightPx)
  }

  @Test
  fun awaitTargetPaintRetriesAfterFullyTransparentFirstPaint() = runTest {
    val handler = DesktopOsrRenderHandler()
    var requests = 0
    val frame = awaitTargetPaint(
      renderHandler = handler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 200.milliseconds,
      retryInterval = 20.milliseconds,
    ) {
      requests++
      if (requests == 1) {
        handler.onPaint(null, false, null, ByteBuffer.allocate(200 * 100 * 4), 200, 100)
      } else {
        handler.onPaint(null, false, null, solidBgraBuffer(200, 100), 200, 100)
      }
    }
    val ready = assertNotNull(frame)
    assertEquals(2, requests)
    assertEquals(200, ready.widthPx)
    assertEquals(100, ready.heightPx)
  }

  @Test
  fun awaitTargetPaintReturnsTransparentFrameWhenPageStaysTransparent() = runTest {
    val handler = DesktopOsrRenderHandler()
    var requests = 0
    val frame = awaitTargetPaint(
      renderHandler = handler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 500.milliseconds,
      retryInterval = 20.milliseconds,
    ) {
      requests++
      handler.onPaint(null, false, null, ByteBuffer.allocate(200 * 100 * 4), 200, 100)
    }
    val ready = assertNotNull(frame)
    assertEquals(2, requests)
    assertEquals(200, ready.widthPx)
    assertEquals(100, ready.heightPx)
  }

  @Test
  fun awaitInitializedBlocksUntilInitializationCallbackFires() {
    val listenerRegistered = CountDownLatch(1)
    val releaseInit = CountDownLatch(1)
    val returned = AtomicBoolean(false)
    val state = AtomicReference(CefApp.CefAppState.INITIALIZING)
    val worker = thread(name = "test-jcef-await") {
      DesktopJcefStartupWait.awaitInitialized(
        registerListener = { onState ->
          listenerRegistered.countDown()
          thread(name = "test-jcef-init") {
            releaseInit.await(5, TimeUnit.SECONDS)
            state.set(CefApp.CefAppState.INITIALIZED)
            onState(CefApp.CefAppState.INITIALIZED)
          }
        },
        currentState = state::get,
        timeout = 5.seconds,
      )
      returned.set(true)
    }
    assertTrue(listenerRegistered.await(5, TimeUnit.SECONDS))
    assertEquals(Thread.State.TIMED_WAITING, awaitThreadState(worker, Thread.State.TIMED_WAITING))
    assertFalse(returned.get())
    releaseInit.countDown()
    worker.join(5_000L)
    assertTrue(returned.get())
  }

  @Test
  fun awaitInitializedFailsFastWhenTerminatedOrTimedOut() {
    assertFailsWith<IllegalStateException> {
      DesktopJcefStartupWait.awaitInitialized(
        registerListener = { onState -> onState(CefApp.CefAppState.TERMINATED) },
        currentState = { CefApp.CefAppState.INITIALIZING },
        timeout = 1.seconds,
      )
    }
    assertFailsWith<IllegalStateException> {
      DesktopJcefStartupWait.awaitInitialized(
        registerListener = {},
        currentState = { CefApp.CefAppState.INITIALIZING },
        timeout = 40.milliseconds,
      )
    }
  }

  @Test
  fun jcefProfilesShareSandboxPolicyAndKeepChatRendererDeadProxyIsolated() {
    val sandboxed = DesktopSandboxPolicy.Decision(
      useOsSandbox = true,
      gateDecision = JavaScriptGateDecision(JavaScriptGateStatus.Allowed),
    )
    val unsandboxed = DesktopSandboxPolicy.Decision(
      useOsSandbox = false,
      gateDecision = JavaScriptGateDecision(JavaScriptGateStatus.UnsupportedFeatures),
    )

    val chatSandboxed = CefSettings()
    DesktopJcefApp.applyProfile(chatSandboxed, DesktopJcefProfile.ChatRenderer, sandboxed)
    assertFalse(chatSandboxed.no_sandbox)
    assertTrue(chatSandboxed.windowless_rendering_enabled)
    assertTrue(chatSandboxed.cookieable_schemes_exclude_defaults)
    assertFalse(chatSandboxed.persist_session_cookies)
    assertNull(chatSandboxed.cache_path)

    val signInSandboxed = CefSettings()
    DesktopJcefApp.applyProfile(signInSandboxed, DesktopJcefProfile.SignInHelper, sandboxed)
    assertFalse(signInSandboxed.no_sandbox)
    assertFalse(signInSandboxed.windowless_rendering_enabled)
    assertFalse(signInSandboxed.cookieable_schemes_exclude_defaults)
    assertFalse(signInSandboxed.persist_session_cookies)
    assertNull(signInSandboxed.cache_path)

    val signInUnsandboxed = CefSettings()
    DesktopJcefApp.applyProfile(signInUnsandboxed, DesktopJcefProfile.SignInHelper, unsandboxed)
    assertTrue(signInUnsandboxed.no_sandbox)

    assertEquals(DesktopJcefConfig.ChromiumArgs, DesktopJcefProfile.ChatRenderer.chromiumArgs)
    assertEquals(DesktopJcefConfig.SignInHelperChromiumArgs, DesktopJcefProfile.SignInHelper.chromiumArgs)
    assertFalse(DesktopJcefProfile.SignInHelper.chromiumArgs.any { it.startsWith("--proxy-server=") })
    assertTrue(DesktopJcefProfile.SignInHelper.chromiumArgs.contains("--disable-background-networking"))
    assertTrue(DesktopJcefProfile.SignInHelper.chromiumArgs.contains("--disable-component-update"))
  }

  @Test
  fun awaitIdempotentDevToolsResultThrowsWhenSingleAttemptLosesResult() = runTest {
    val call = IdempotentDevToolsCall("Runtime.evaluate", """{"expression":"'0'"}""")
    val dispatchedCalls = mutableListOf<IdempotentDevToolsCall>()
    val failure = assertFailsWith<LostDevToolsResultException> {
      awaitIdempotentDevToolsResult(
        call = call,
        attemptTimeout = 50.milliseconds,
        maxAttempts = 1,
      ) { dispatched ->
        dispatchedCalls += dispatched
        CompletableFuture()
      }
    }
    assertEquals("Runtime.evaluate", failure.method)
    assertEquals(1, failure.lostAttempts)
    assertEquals(listOf(call), dispatchedCalls)
  }

  @Test
  fun awaitIdempotentDevToolsResultRecoversOnReissueWhenFirstResultIsLost() = runTest {
    val call = IdempotentDevToolsCall("Runtime.evaluate", """{"expression":"'0'"}""")
    val dispatchedCalls = mutableListOf<IdempotentDevToolsCall>()
    val recovered = awaitIdempotentDevToolsResult(
      call = call,
      attemptTimeout = 50.milliseconds,
    ) { dispatched ->
      dispatchedCalls += dispatched
      if (dispatchedCalls.size == 1) CompletableFuture() else CompletableFuture.completedFuture("0")
    }
    assertEquals("0", recovered)
    assertEquals(listOf(call, call), dispatchedCalls)
  }

  @Test
  fun awaitIdempotentDevToolsResultThrowsAfterExhaustingLostAttempts() = runTest {
    val call = IdempotentDevToolsCall("Runtime.evaluate", """{"expression":"'0'"}""")
    var attempts = 0
    val exhausted = assertFailsWith<LostDevToolsResultException> {
      awaitIdempotentDevToolsResult(
        call = call,
        attemptTimeout = 50.milliseconds,
      ) {
        attempts++
        CompletableFuture()
      }
    }
    assertEquals("Runtime.evaluate", exhausted.method)
    assertEquals(MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS, exhausted.lostAttempts)
    assertEquals(MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS, attempts)
    assertTrue(exhausted.message.orEmpty().contains("Runtime.evaluate"))
    assertTrue(exhausted.message.orEmpty().contains("$MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS"))
  }

  @Test
  fun awaitIdempotentDevToolsResultKeepsSlowEarlierAttemptWhenReissueStarts() = runTest {
    val call = IdempotentDevToolsCall("Runtime.evaluate", """{"expression":"'slow'"}""")
    val first = CompletableFuture<String>()
    var attempts = 0
    val completer = launch {
      delay(120.milliseconds)
      first.complete("from-first")
    }
    val result = awaitIdempotentDevToolsResult(
      call = call,
      attemptTimeout = 50.milliseconds,
    ) {
      attempts++
      if (attempts == 1) first else CompletableFuture()
    }
    completer.join()
    assertEquals("from-first", result)
    assertTrue(attempts >= 2)
  }

  @Test
  fun awaitIdempotentDevToolsResultThrowsDevToolsFailureWithoutReissue() = runTest {
    val call = IdempotentDevToolsCall("Runtime.evaluate")
    var attempts = 0
    val failure = assertFailsWith<IllegalStateException> {
      awaitIdempotentDevToolsResult(
        call = call,
        attemptTimeout = 50.milliseconds,
      ) {
        attempts++
        CompletableFuture.failedFuture(CompletionException(IllegalStateException("Execution context was destroyed")))
      }
    }
    assertEquals("Execution context was destroyed", failure.message)
    assertEquals(1, attempts)
  }

  @Test
  fun awaitSingleDevToolsResultDispatchesOnceForSlowPromiseAndThrowsOnFailureOrLoss() = runTest {
    val slowFuture = CompletableFuture<String>()
    var slowAttempts = 0
    val completer = launch {
      delay(3.seconds)
      slowFuture.complete("settled")
    }
    val slowResult = awaitSingleDevToolsResult(method = "Runtime.evaluate", timeout = 5.seconds) {
      slowAttempts++
      slowFuture
    }
    completer.join()
    assertEquals("settled", slowResult)
    assertEquals(1, slowAttempts)

    var failedAttempts = 0
    val failed = assertFailsWith<IllegalStateException> {
      awaitSingleDevToolsResult(method = "Runtime.evaluate", timeout = 2.seconds) {
        failedAttempts++
        CompletableFuture.failedFuture(IllegalStateException("boom"))
      }
    }
    assertEquals("boom", failed.message)
    assertEquals(1, failedAttempts)

    val lost = assertFailsWith<LostDevToolsResultException> {
      awaitSingleDevToolsResult(method = "Runtime.evaluate", timeout = 50.milliseconds) {
        CompletableFuture()
      }
    }
    assertEquals(1, lost.lostAttempts)
  }

  @Test
  fun evaluateSingleOrNullReturnsNullWithoutReissueOnLossOrFailure() = runTest {
    var lostAttempts = 0
    assertNull(
      evaluateSingleOrNull(timeout = 50.milliseconds) {
        lostAttempts++
        CompletableFuture()
      },
    )
    assertEquals(1, lostAttempts)

    var failedAttempts = 0
    assertNull(
      evaluateSingleOrNull(timeout = 50.milliseconds) {
        failedAttempts++
        CompletableFuture.failedFuture(IllegalStateException("boom"))
      },
    )
    assertEquals(1, failedAttempts)
  }

  @Test
  fun awaitTargetPaintRequireOpaqueWaitsPastRepeatedTransparentFramesAndReturnsNullOnTimeout() = runTest {
    val recoveringHandler = DesktopOsrRenderHandler()
    var recoveringRequests = 0
    val recovered = awaitTargetPaint(
      renderHandler = recoveringHandler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 500.milliseconds,
      retryInterval = 20.milliseconds,
      allowTransparentFallback = false,
    ) {
      recoveringRequests++
      val buffer = if (recoveringRequests < 4) ByteBuffer.allocate(200 * 100 * 4) else solidBgraBuffer(200, 100)
      recoveringHandler.onPaint(null, false, null, buffer, 200, 100)
    }
    val ready = assertNotNull(recovered)
    assertEquals(4, recoveringRequests)
    assertEquals(200, ready.widthPx)
    assertEquals(100, ready.heightPx)

    val blankHandler = DesktopOsrRenderHandler()
    val timedOut = awaitTargetPaint(
      renderHandler = blankHandler,
      expectedWidthPx = 200,
      expectedHeightPx = 100,
      timeout = 100.milliseconds,
      retryInterval = 20.milliseconds,
      allowTransparentFallback = false,
    ) {
      blankHandler.onPaint(null, false, null, ByteBuffer.allocate(200 * 100 * 4), 200, 100)
    }
    assertNull(timedOut)
  }

  private fun solidBgraBuffer(width: Int, height: Int): ByteBuffer =
    ByteBuffer.wrap(ByteArray(width * height * 4) { index -> if (index % 4 == 3) 0xFF.toByte() else 0x40.toByte() })
}
