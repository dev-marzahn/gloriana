package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.ImageFetcher
import dev.marzahn.gloriana.ui.rendering.web.document.ContentSecurityPolicy
import dev.marzahn.gloriana.ui.rendering.web.document.CspSource
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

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
  private val probeRevision: Int = AndroidWebViewSelfProbe.PROBE_REVISION,
) : JavaScriptGate {
  private val lock = Mutex()

  override suspend fun evaluate(): JavaScriptGateDecision = lock.withLock {
    val rawVersion = currentVersion()
    val parsed = WebViewVersion.parse(rawVersion)
    when {
      !supportsRequiredFeatures() -> JavaScriptGateDecision(JavaScriptGateStatus.UnsupportedFeatures)
      rawVersion == null || parsed == null || parsed < minimumVersion ->
        JavaScriptGateDecision(JavaScriptGateStatus.VersionTooOld)
      else -> evaluateProbe(probeCacheKey(rawVersion, probeRevision))
    }
  }

  private suspend fun evaluateProbe(cacheKey: String): JavaScriptGateDecision {
    val cached = probeResultStore.readCachedResult(cacheKey)
    val passed = cached ?: runAndStoreProbe(cacheKey)
    val status = if (passed) JavaScriptGateStatus.Allowed else JavaScriptGateStatus.ProbeFailed
    return JavaScriptGateDecision(status)
  }

  private suspend fun runAndStoreProbe(cacheKey: String): Boolean {
    val outcome = try {
      runSelfProbe()
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      SelfProbeOutcome.Incomplete
    }
    return when (outcome) {
      SelfProbeOutcome.Passed -> {
        probeResultStore.writeResult(cacheKey, passed = true)
        true
      }
      SelfProbeOutcome.Failed -> {
        probeResultStore.writeResult(cacheKey, passed = false)
        false
      }
      SelfProbeOutcome.Incomplete -> false
    }
  }
}

internal fun probeCacheKey(version: String, revision: Int): String = "$version#r$revision"

fun interface DeadProxyInstaller {
  suspend fun install(proxyRule: String): Boolean
}

private enum class ProxyState {
  Idle,
  Installed,
  Suspended,
  SuspendedReinstallPending,
}

class ProcessDeadProxy(
  private val installer: DeadProxyInstaller,
  private val proxyRule: String = AndroidWebViewHardening.DEAD_LOCAL_PROXY,
) {
  private val lock = Mutex()
  private var state = ProxyState.Idle

  suspend fun ensureInstalled(): Boolean = lock.withLock {
    when (state) {
      ProxyState.Idle -> {
        val applied = installer.install(proxyRule)
        if (applied) state = ProxyState.Installed
        applied
      }
      ProxyState.Installed -> true
      ProxyState.Suspended -> {
        state = ProxyState.SuspendedReinstallPending
        false
      }
      ProxyState.SuspendedReinstallPending -> false
    }
  }

  suspend fun suspendForSignIn(clear: suspend () -> Boolean): Boolean = lock.withLock {
    when (state) {
      ProxyState.Idle -> {
        state = ProxyState.Suspended
        true
      }
      ProxyState.Suspended, ProxyState.SuspendedReinstallPending -> true
      ProxyState.Installed -> {
        state = ProxyState.Idle
        val cleared = clear()
        if (cleared) {
          state = ProxyState.SuspendedReinstallPending
        }
        cleared
      }
    }
  }

  suspend fun resumeAfterSignIn(): Boolean = lock.withLock {
    when (state) {
      ProxyState.Idle, ProxyState.Installed -> true
      ProxyState.Suspended -> {
        state = ProxyState.Idle
        true
      }
      ProxyState.SuspendedReinstallPending -> {
        val applied = installer.install(proxyRule)
        state = if (applied) ProxyState.Installed else ProxyState.Idle
        applied
      }
    }
  }
}

fun interface SignInWebViewLease {
  suspend fun release()
}

class InteractiveSignInWebViewGuard(
  private val deadProxy: ProcessDeadProxy,
  private val clearProxy: suspend () -> Boolean,
  private val setAcceptCookies: (Boolean) -> Unit,
) {
  private val lock = Mutex()
  private var activeCount = 0

  @Volatile
  private var active = false

  val isActive: Boolean get() = active

  suspend fun enter(): SignInWebViewLease? = lock.withLock {
    if (activeCount == 0 && !deadProxy.suspendForSignIn(clearProxy)) {
      return@withLock null
    }
    activeCount += 1
    active = true
    setAcceptCookies(true)
    val released = AtomicBoolean(false)
    SignInWebViewLease {
      if (released.compareAndSet(false, true)) {
        exit()
      }
    }
  }

  fun disableCookiesForHardenedView(disableThirdPartyCookies: () -> Unit) {
    if (!active) {
      setAcceptCookies(false)
    }
    disableThirdPartyCookies()
  }

  private suspend fun exit() = lock.withLock {
    if (activeCount == 0) return@withLock
    activeCount -= 1
    if (activeCount == 0) {
      active = false
      setAcceptCookies(false)
      deadProxy.resumeAfterSignIn()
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
  matches: (T, Boolean) -> Boolean = { _, _ -> true },
  createRenderer: suspend (dark: Boolean, evaluateJavaScript: suspend () -> JavaScriptGateDecision) -> T,
): WebRendererPool<T> = BoundedWebRendererPool(capacity, matches) { dark ->
  deadProxy.ensureInstalled()
  createRenderer(dark) { evaluateEffectiveJavaScriptDecision(gate, deadProxy) }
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

object WebViewDefaults {
  const val DEAD_LOCAL_PROXY: String = "127.0.0.1:1"
}

object AndroidWebViewHardening {
  const val ANDROID_POOL_CAPACITY: Int = 2
  const val DEAD_LOCAL_PROXY: String = WebViewDefaults.DEAD_LOCAL_PROXY
  val ALL_ORIGINS: Set<String> = setOf("*")
  val MINIMUM_ANDROID_WEBVIEW_VERSION: WebViewVersion = WebViewVersion(listOf(83, 0, 0, 0))
  val HardenedSettings: HardenedWebViewSettings = HardenedWebViewSettings()
  internal val ScriptsRefusedPolicy: ContentSecurityPolicy =
    ContentSecurityPolicy.Document.copy(scriptSrc = CspSource.None)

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
  const val PROBE_REVISION: Int = 2
  private const val PASS_TOKEN: String = "PASS"

  val ProbeHeaders: Map<String, String> = WebDocument.Headers +
    ContentSecurityPolicy.Document.copy(frameSrc = CspSource.About, childSrc = CspSource.About).header +
    ImageFetcher.ResponseHeaders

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
      function checkMain(win) {
        var found = [];
        for (var i = 0; i < names.length; i++) {
          if (typeof win[names[i]] !== 'undefined') found.push('main:' + names[i]);
        }
        if (win.navigator && typeof win.navigator.sendBeacon !== 'undefined') {
          found.push('main:navigator.sendBeacon');
        }
        return found;
      }
      function checkChild(win) {
        var found = [];
        for (var i = 0; i < names.length; i++) {
          try {
            if (typeof win[names[i]] !== 'undefined') found.push('child:' + names[i]);
          } catch (e) {
            if (!e || e.name !== 'SecurityError') {
              found.push('child:ERR:' + (e && e.name ? e.name : 'unknown'));
            }
          }
        }
        try {
          if (win.navigator && typeof win.navigator.sendBeacon !== 'undefined') {
            found.push('child:navigator.sendBeacon');
          }
        } catch (e) {
          if (!e || e.name !== 'SecurityError') {
            found.push('child:ERR:' + (e && e.name ? e.name : 'unknown'));
          }
        }
        return found;
      }
      var remaining = checkMain(window);
      var frame = document.createElement('iframe');
      frame.src = 'about:blank';
      document.body.appendChild(frame);
      var child = frame.contentWindow;
      if (!child) return 'NO_CHILD_FRAME';
      remaining = remaining.concat(checkChild(child));
      frame.remove();
      return remaining.length === 0 ? '$PASS_TOKEN' : remaining.join(',');
    })();
  """.trimIndent()

  fun isPassedResult(rawJsResult: String?): Boolean =
    rawJsResult?.trim() == "\"$PASS_TOKEN\""
}
