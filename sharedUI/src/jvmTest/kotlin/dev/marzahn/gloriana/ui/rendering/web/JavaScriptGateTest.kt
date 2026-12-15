package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private val ProbeScriptLimits = ScriptLimits(
  perCall = 5.seconds,
  perTask = 10.seconds,
  memoryBytes = 8L * 1024 * 1024,
)

private class InMemoryProbeResultStore : ProbeResultStore {
  private var cachedVersion: String? = null
  private var cachedPassed: Boolean? = null

  override fun readCachedResult(version: String): Boolean? =
    if (cachedVersion == version) cachedPassed else null

  override fun writeResult(version: String, passed: Boolean) {
    cachedVersion = version
    cachedPassed = passed
  }
}

class JavaScriptGateTest {
  @Test
  fun deviceMissingRequiredWebViewFeaturesFailsGateWithJavaScriptOff() = runTest {
    var probeCalls = 0
    val gate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { false },
      currentVersion = { "131.0.6778.200" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = InMemoryProbeResultStore(),
      runSelfProbe = {
        probeCalls += 1
        SelfProbeOutcome.Passed
      },
    )

    val decision = gate.evaluate()

    assertEquals(JavaScriptGateStatus.UnsupportedFeatures, decision.status)
    assertFalse(decision.isAllowed)
    assertFalse(decision.allowsJavaScript(requested = true))
    assertEquals(0, probeCalls)
  }

  @Test
  fun deviceBelowMinimumWebViewVersionFailsGateWithJavaScriptOff() = runTest {
    var probeCalls = 0
    val gate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "82.0.4085.128" },
      minimumVersion = WebViewVersion(listOf(83, 0, 0, 0)),
      probeResultStore = InMemoryProbeResultStore(),
      runSelfProbe = {
        probeCalls += 1
        SelfProbeOutcome.Passed
      },
    )

    val decision = gate.evaluate()

    assertEquals(JavaScriptGateStatus.VersionTooOld, decision.status)
    assertFalse(decision.allowsJavaScript(requested = true))
    assertEquals(0, probeCalls)
  }

  @Test
  fun deviceWithUnparseableOrMissingWebViewVersionFailsGate() = runTest {
    val missingGate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { null },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = InMemoryProbeResultStore(),
      runSelfProbe = { SelfProbeOutcome.Passed },
    )
    val malformedGate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "83.0-beta" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = InMemoryProbeResultStore(),
      runSelfProbe = { SelfProbeOutcome.Passed },
    )

    assertEquals(JavaScriptGateStatus.VersionTooOld, missingGate.evaluate().status)
    assertEquals(JavaScriptGateStatus.VersionTooOld, malformedGate.evaluate().status)
    assertNull(WebViewVersion.parse(""))
    assertNull(WebViewVersion.parse("abc"))
  }

  @Test
  fun deviceWhoseSelfProbeFailsRendersTier2WithJavaScriptOffAndPersistsFailure() = runTest {
    var probeCalls = 0
    val store = InMemoryProbeResultStore()
    val failingGate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "131.0.6778.200" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = store,
      runSelfProbe = {
        probeCalls += 1
        SelfProbeOutcome.Failed
      },
    )

    val first = failingGate.evaluate()
    assertEquals(JavaScriptGateStatus.ProbeFailed, first.status)
    assertFalse(first.allowsJavaScript(requested = true))
    assertEquals(false, store.readCachedResult(probeCacheKey("131.0.6778.200", AndroidWebViewSelfProbe.PROBE_REVISION)))

    val second = failingGate.evaluate()
    assertEquals(JavaScriptGateStatus.ProbeFailed, second.status)
    assertEquals(1, probeCalls)
  }

  @Test
  fun incompleteOrThrowingProbeIsNotPersistedForTheVersion() = runTest {
    var attempts = 0
    val store = InMemoryProbeResultStore()
    val gate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "131.0.6778.200" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = store,
      runSelfProbe = {
        attempts += 1
        when (attempts) {
          1 -> SelfProbeOutcome.Incomplete
          2 -> error("transient WebView crash")
          else -> SelfProbeOutcome.Passed
        }
      },
    )

    val key = probeCacheKey("131.0.6778.200", AndroidWebViewSelfProbe.PROBE_REVISION)
    assertEquals(JavaScriptGateStatus.ProbeFailed, gate.evaluate().status)
    assertNull(store.readCachedResult(key))

    assertEquals(JavaScriptGateStatus.ProbeFailed, gate.evaluate().status)
    assertNull(store.readCachedResult(key))

    assertEquals(JavaScriptGateStatus.Allowed, gate.evaluate().status)
    assertEquals(true, store.readCachedResult(key))
    assertEquals(3, attempts)
  }

  @Test
  fun passingGateCachesPerVersionAndRerunsWhenWebViewVersionChanges() = runTest {
    var version = "131.0.6778.200"
    var probeOutcome = SelfProbeOutcome.Passed
    var probeCalls = 0
    val store = InMemoryProbeResultStore()
    val gate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { version },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = store,
      runSelfProbe = {
        probeCalls += 1
        probeOutcome
      },
    )

    val first = gate.evaluate()
    assertEquals(JavaScriptGateStatus.Allowed, first.status)
    assertTrue(first.allowsJavaScript(requested = true))
    assertFalse(first.allowsJavaScript(requested = false))
    assertEquals(1, probeCalls)

    val second = gate.evaluate()
    assertEquals(JavaScriptGateStatus.Allowed, second.status)
    assertEquals(1, probeCalls)

    version = "132.0.6834.10"
    probeOutcome = SelfProbeOutcome.Failed
    val afterUpdate = gate.evaluate()
    assertEquals(JavaScriptGateStatus.ProbeFailed, afterUpdate.status)
    assertFalse(afterUpdate.allowsJavaScript(requested = true))
    assertEquals(2, probeCalls)
  }

  @Test
  fun processDeadProxyInstallsOnceAndBlocksJavaScriptWhenProxyInstallFails() = runTest {
    val installedRules = mutableListOf<String>()
    var shouldSucceed = false
    val deadProxy = ProcessDeadProxy(
      installer = { rule ->
        installedRules += rule
        shouldSucceed
      },
    )
    val allowedGate = object : JavaScriptGate {
      override suspend fun evaluate(): JavaScriptGateDecision =
        JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
    }

    val whenProxyFails = evaluateEffectiveJavaScriptDecision(allowedGate, deadProxy)
    assertEquals(JavaScriptGateStatus.ProbeFailed, whenProxyFails.status)
    assertFalse(whenProxyFails.allowsJavaScript(requested = true))
    assertEquals(listOf(AndroidWebViewHardening.DEAD_LOCAL_PROXY), installedRules)

    shouldSucceed = true
    val firstSuccess = evaluateEffectiveJavaScriptDecision(allowedGate, deadProxy)
    val secondSuccess = evaluateEffectiveJavaScriptDecision(allowedGate, deadProxy)
    assertEquals(JavaScriptGateStatus.Allowed, firstSuccess.status)
    assertEquals(JavaScriptGateStatus.Allowed, secondSuccess.status)
    assertEquals(2, installedRules.size)
  }

  @Test
  fun gatedPoolInstallsDeadProxyOnCreateAndReEvaluatesGatePerLoadAfterIncompleteProbe() = runTest {
    var proxyCalls = 0
    var proxyReady = false
    val deadProxy = ProcessDeadProxy(
      installer = {
        proxyCalls += 1
        proxyReady
      },
    )
    var probeCalls = 0
    val gate = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "131.0.6778.200" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = InMemoryProbeResultStore(),
      runSelfProbe = {
        probeCalls += 1
        if (probeCalls == 1) SelfProbeOutcome.Incomplete else SelfProbeOutcome.Passed
      },
    )

    val pool = createGatedWebRendererPool(
      capacity = 1,
      gate = gate,
      deadProxy = deadProxy,
    ) { _, evaluateJavaScript ->
      object : WebRenderer {
        override var javaScriptEnabled: Boolean = false
          private set

        override suspend fun load(page: WebPage, javaScriptRequested: Boolean, onLinkTap: ((String) -> Unit)?) {
          javaScriptEnabled = if (javaScriptRequested) {
            evaluateJavaScript().allowsJavaScript(requested = true)
          } else {
            false
          }
        }

        override suspend fun reset() {
          javaScriptEnabled = false
        }

        override suspend fun destroy() {
          javaScriptEnabled = false
        }
      }
    }

    val page = WebPage("<html></html>", AllowedWebImages.Empty)
    val first = pool.acquire()
    assertEquals(1, proxyCalls)
    first.load(page, javaScriptRequested = true)
    assertFalse(first.javaScriptEnabled)
    pool.release(first)

    proxyReady = true
    val reused = pool.acquire()
    reused.load(page, javaScriptRequested = true)
    assertTrue(reused.javaScriptEnabled)
    pool.release(reused)
    pool.close()
  }

  @Test
  fun probeRerunsWhenProbeRevisionChanges() = runTest {
    val store = InMemoryProbeResultStore()
    var probeCalls = 0
    val rev1 = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "133.0.6943.137" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = store,
      runSelfProbe = {
        probeCalls += 1
        SelfProbeOutcome.Failed
      },
      probeRevision = 1,
    )
    assertEquals(JavaScriptGateStatus.ProbeFailed, rev1.evaluate().status)
    assertEquals(1, probeCalls)

    val rev2 = VersionedJavaScriptGate(
      supportsRequiredFeatures = { true },
      currentVersion = { "133.0.6943.137" },
      minimumVersion = AndroidWebViewHardening.MINIMUM_ANDROID_WEBVIEW_VERSION,
      probeResultStore = store,
      runSelfProbe = {
        probeCalls += 1
        SelfProbeOutcome.Passed
      },
      probeRevision = 2,
    )
    assertEquals(JavaScriptGateStatus.Allowed, rev2.evaluate().status)
    assertEquals(2, probeCalls)
  }

  @Test
  fun probeHeadersDeriveFromDocumentCspOverridingOnlyFrameDirectives() {
    val probeCsp = AndroidWebViewSelfProbe.ProbeHeaders["Content-Security-Policy"]
    assertEquals(AndroidWebViewSelfProbe.ProbeContentSecurityPolicy, probeCsp)
    assertTrue(probeCsp!!.contains("sandbox allow-scripts;"))
    assertTrue(probeCsp.contains("frame-src about:;"))
    assertTrue(probeCsp.contains("child-src about:;"))
    assertFalse(probeCsp.contains("frame-src 'none'"))
    assertFalse(probeCsp.contains("child-src 'none'"))
  }

  @Test
  fun selfProbeDetectsLeakedApisInMainAndAboutBlankChildFrame() = runBlocking {
    val app = koinApplication { modules(scriptEngineModule) }
    try {
      app.koin.get<ScriptEngine>().open(ProbeScriptLimits).use { session ->
        val passing = assertIs<ScriptResult.Value<String>>(
          session.evaluate(probeHarness(ChildFrameMode.Hardened)),
        )
        assertTrue(AndroidWebViewSelfProbe.isPassedResult(passing.value), "Unexpected probe output: ${passing.value}")

        val leakingChild = assertIs<ScriptResult.Value<String>>(
          session.evaluate(probeHarness(ChildFrameMode.Leaking)),
        )
        assertFalse(AndroidWebViewSelfProbe.isPassedResult(leakingChild.value))
        assertTrue(leakingChild.value.contains("child:RTCPeerConnection"))

        val crossOriginIsolatedChild = assertIs<ScriptResult.Value<String>>(
          session.evaluate(probeHarness(ChildFrameMode.CrossOrigin)),
        )
        assertTrue(
          AndroidWebViewSelfProbe.isPassedResult(crossOriginIsolatedChild.value),
          "Unexpected probe output: ${crossOriginIsolatedChild.value}",
        )

        val unexpectedChildError = assertIs<ScriptResult.Value<String>>(
          session.evaluate(probeHarness(ChildFrameMode.UnexpectedError)),
        )
        assertFalse(AndroidWebViewSelfProbe.isPassedResult(unexpectedChildError.value))
        assertTrue(unexpectedChildError.value.contains("child:ERR:TypeError"))
      }
    } finally {
      app.close()
    }
  }

  @Test
  fun probeResultParserAcceptsOnlyExactPassToken() {
    assertTrue(AndroidWebViewSelfProbe.isPassedResult("\"PASS\""))
    assertFalse(AndroidWebViewSelfProbe.isPassedResult("\"main:fetch\""))
    assertFalse(AndroidWebViewSelfProbe.isPassedResult("\"NO_CHILD_FRAME\""))
    assertFalse(AndroidWebViewSelfProbe.isPassedResult("null"))
    assertFalse(AndroidWebViewSelfProbe.isPassedResult(null))
  }
}

private enum class ChildFrameMode {
  Hardened,
  Leaking,
  CrossOrigin,
  UnexpectedError,
}

private fun probeHarness(mode: ChildFrameMode): String = """
  function makeEnv() {
    var env = {
      RTCPeerConnection: function() {},
      webkitRTCPeerConnection: function() {},
      mozRTCPeerConnection: function() {},
      msRTCPeerConnection: function() {},
      RTCDataChannel: function() {},
      WebSocket: function() {},
      EventSource: function() {},
      fetch: function() {},
      XMLHttpRequest: function() {},
      open: function() {},
      Worker: function() {},
      SharedWorker: function() {},
      navigator: { sendBeacon: function() {} }
    };
    return env;
  }
  function makeThrowingChild(errorName) {
    return new Proxy({}, {
      get: function() {
        var err = new Error('blocked');
        err.name = errorName;
        throw err;
      }
    });
  }
  function runStartOn(env) {
    var fn = new Function('globalThis', 'window', 'navigator', ${jsStringLiteral(WebDocument.StartScript)});
    fn(env, env, env.navigator);
  }
  var mainEnv = makeEnv();
  runStartOn(mainEnv);
  var childEnv = ${
  when (mode) {
    ChildFrameMode.Hardened -> "(function(){ var c = makeEnv(); runStartOn(c); return c; })()"
    ChildFrameMode.Leaking -> "makeEnv()"
    ChildFrameMode.CrossOrigin -> "makeThrowingChild('SecurityError')"
    ChildFrameMode.UnexpectedError -> "makeThrowingChild('TypeError')"
  }
};
  var fakeDocument = {
    body: { appendChild: function() {} },
    createElement: function() {
      return {
        src: '',
        contentWindow: childEnv,
        remove: function() {}
      };
    }
  };
  var runProbe = new Function('window', 'document', 'return ' + ${jsStringLiteral(AndroidWebViewSelfProbe.ProbeScript)});
  JSON.stringify(runProbe(mainEnv, fakeDocument));
""".trimIndent()

private fun jsStringLiteral(value: String): String =
  "\"" + value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\n", "\\n")
    .replace("\r", "\\r") + "\""
