package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class WebViewVersion(val segments: List<Int>) : Comparable<WebViewVersion> {
  init {
    require(segments.isNotEmpty() && segments.all { it >= 0 }) { "Invalid WebView version" }
  }

  override fun compareTo(other: WebViewVersion): Int {
    val count = maxOf(segments.size, other.segments.size)
    for (index in 0 until count) {
      val left = segments.getOrElse(index) { 0 }
      val right = other.segments.getOrElse(index) { 0 }
      if (left != right) return left.compareTo(right)
    }
    return 0
  }

  companion object {
    fun parse(raw: String?): WebViewVersion? {
      val trimmed = raw?.trim().orEmpty()
      if (trimmed.isEmpty()) return null
      val parts = trimmed.split('.')
      val numbers = parts.mapNotNull(::parseSegment)
      return if (numbers.size == parts.size) WebViewVersion(numbers) else null
    }

    private fun parseSegment(part: String): Int? =
      if (part.isNotEmpty() && part.all { it in '0'..'9' }) part.toIntOrNull() else null
  }
}

enum class SelfProbeOutcome {
  Passed,
  Failed,
  Incomplete,
}

interface ProbeResultStore {
  fun readCachedResult(version: String): Boolean?

  fun writeResult(version: String, passed: Boolean)
}

class VersionedJavaScriptGate(
  private val supportsRequiredFeatures: () -> Boolean,
  private val currentVersion: () -> String?,
  private val minimumVersion: WebViewVersion,
  private val probeResultStore: ProbeResultStore,
  private val runSelfProbe: suspend () -> SelfProbeOutcome,
) : JavaScriptGate {
  private val lock = Mutex()

  override suspend fun evaluate(): JavaScriptGateDecision = lock.withLock {
    val rawVersion = currentVersion()
    val parsed = WebViewVersion.parse(rawVersion)
    when {
      !supportsRequiredFeatures() -> JavaScriptGateDecision(JavaScriptGateStatus.UnsupportedFeatures)
      rawVersion == null || parsed == null || parsed < minimumVersion ->
        JavaScriptGateDecision(JavaScriptGateStatus.VersionTooOld)
      else -> evaluateProbe(rawVersion)
    }
  }

  private suspend fun evaluateProbe(rawVersion: String): JavaScriptGateDecision {
    val cached = probeResultStore.readCachedResult(rawVersion)
    val passed = cached ?: runAndStoreProbe(rawVersion)
    val status = if (passed) JavaScriptGateStatus.Allowed else JavaScriptGateStatus.ProbeFailed
    return JavaScriptGateDecision(status)
  }

  private suspend fun runAndStoreProbe(rawVersion: String): Boolean {
    val outcome = try {
      runSelfProbe()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      SelfProbeOutcome.Incomplete
    }
    return when (outcome) {
      SelfProbeOutcome.Passed -> {
        probeResultStore.writeResult(rawVersion, passed = true)
        true
      }
      SelfProbeOutcome.Failed -> {
        probeResultStore.writeResult(rawVersion, passed = false)
        false
      }
      SelfProbeOutcome.Incomplete -> false
    }
  }
}

fun interface DeadProxyInstaller {
  suspend fun install(proxyRule: String): Boolean
}

class ProcessDeadProxy(
  private val installer: DeadProxyInstaller,
  private val proxyRule: String = AndroidWebViewHardening.DEAD_LOCAL_PROXY,
) {
  private val lock = Mutex()
  private var installed = false

  suspend fun ensureInstalled(): Boolean = lock.withLock {
    if (installed) {
      true
    } else {
      val applied = installer.install(proxyRule)
      if (applied) installed = true
      applied
    }
  }
}

suspend fun evaluateEffectiveJavaScriptDecision(
  gate: JavaScriptGate,
  deadProxy: ProcessDeadProxy,
): JavaScriptGateDecision {
  val decision = gate.evaluate()
  val proxyInstalled = deadProxy.ensureInstalled()
  return if (proxyInstalled) decision else JavaScriptGateDecision(JavaScriptGateStatus.ProbeFailed)
}

fun <T : WebRenderer> createGatedWebRendererPool(
  capacity: Int,
  gate: JavaScriptGate,
  deadProxy: ProcessDeadProxy,
  createRenderer: suspend (evaluateJavaScript: suspend () -> JavaScriptGateDecision) -> T,
): WebRendererPool<T> = BoundedWebRendererPool(capacity) {
  deadProxy.ensureInstalled()
  createRenderer { evaluateEffectiveJavaScriptDecision(gate, deadProxy) }
}

data class HardenedWebViewSettings(
  val javaScriptEnabled: Boolean = false,
  val javaScriptCanOpenWindowsAutomatically: Boolean = false,
  val supportMultipleWindows: Boolean = false,
  val allowFileAccess: Boolean = false,
  val allowContentAccess: Boolean = false,
  val allowFileAccessFromFileUrls: Boolean = false,
  val allowUniversalAccessFromFileUrls: Boolean = false,
  val domStorageEnabled: Boolean = false,
  val databaseEnabled: Boolean = false,
  val geolocationEnabled: Boolean = false,
  val blockNetworkLoads: Boolean = true,
  val noCache: Boolean = true,
  val blockMixedContent: Boolean = true,
  val safeBrowsingEnabled: Boolean = false,
)

interface WebViewHardeningTarget {
  fun applySettings(settings: HardenedWebViewSettings)

  fun disableCookies()

  fun disableServiceWorkers()

  fun installDocumentStartScript(script: String, allowedOrigins: Set<String>)
}

object AndroidWebViewHardening {
  const val ANDROID_POOL_CAPACITY: Int = 2
  const val DEAD_LOCAL_PROXY: String = "127.0.0.1:1"
  val ALL_ORIGINS: Set<String> = setOf("*")
  val MINIMUM_ANDROID_WEBVIEW_VERSION: WebViewVersion = WebViewVersion(listOf(83, 0, 0, 0))
  val HardenedSettings: HardenedWebViewSettings = HardenedWebViewSettings()

  fun applyTo(target: WebViewHardeningTarget) {
    target.applySettings(HardenedSettings)
    target.disableCookies()
    target.disableServiceWorkers()
    target.installDocumentStartScript(WebDocument.StartScript, ALL_ORIGINS)
  }
}

object AndroidWebViewSelfProbe {
  const val PROBE_URL: String = "${WebDocument.ASSET_ORIGIN}/probe.html"
  const val PROBE_HTML: String = "<!DOCTYPE html><html><head></head><body></body></html>"
  private const val PASS_TOKEN: String = "PASS"

  val ProbeHeaders: Map<String, String> = mapOf(
    "Content-Security-Policy" to (
      "default-src 'none'; " +
        "script-src 'unsafe-inline'; " +
        "frame-src about:; " +
        "child-src about:; " +
        "connect-src 'none'; " +
        "object-src 'none'; " +
        "base-uri 'none'; " +
        "form-action 'none'"
      ),
    "X-DNS-Prefetch-Control" to "off",
  ) + ImageFetcher.ResponseHeaders

  val ProbeScript: String = """
    (function() {
      'use strict';
      var names = [
        'RTCPeerConnection',
        'webkitRTCPeerConnection',
        'mozRTCPeerConnection',
        'msRTCPeerConnection',
        'RTCDataChannel',
        'WebSocket',
        'EventSource',
        'fetch',
        'XMLHttpRequest',
        'open',
        'Worker',
        'SharedWorker'
      ];
      function check(win, prefix) {
        var found = [];
        for (var i = 0; i < names.length; i++) {
          if (typeof win[names[i]] !== 'undefined') found.push(prefix + names[i]);
        }
        if (win.navigator && typeof win.navigator.sendBeacon !== 'undefined') {
          found.push(prefix + 'navigator.sendBeacon');
        }
        return found;
      }
      var remaining = check(window, 'main:');
      var frame = document.createElement('iframe');
      frame.src = 'about:blank';
      document.body.appendChild(frame);
      var child = frame.contentWindow;
      if (!child) return 'NO_CHILD_FRAME';
      remaining = remaining.concat(check(child, 'child:'));
      frame.remove();
      return remaining.length === 0 ? '$PASS_TOKEN' : remaining.join(',');
    })();
  """.trimIndent()

  fun isPassedResult(rawJsResult: String?): Boolean =
    rawJsResult?.trim() == "\"$PASS_TOKEN\""
}
