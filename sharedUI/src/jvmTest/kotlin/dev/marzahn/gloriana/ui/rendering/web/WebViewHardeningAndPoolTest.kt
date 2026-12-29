package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WebViewHardeningAndPoolTest {
  @Test
  fun eachListedWebViewSettingIsOffOnAPooledView() = runTest {
    val pool = BoundedWebRendererPool(AndroidWebViewHardening.ANDROID_POOL_CAPACITY) {
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(target)
    }

    val renderer = pool.acquire()
    val target = renderer.target
    val applied = requireNotNull(target.appliedSettings)

    assertFalse(applied.javaScriptEnabled)
    assertFalse(applied.javaScriptCanOpenWindowsAutomatically)
    assertFalse(applied.supportMultipleWindows)
    assertFalse(applied.allowFileAccess)
    assertFalse(applied.allowContentAccess)
    assertFalse(applied.allowFileAccessFromFileUrls)
    assertFalse(applied.allowUniversalAccessFromFileUrls)
    assertFalse(applied.domStorageEnabled)
    assertFalse(applied.databaseEnabled)
    assertFalse(applied.geolocationEnabled)
    assertTrue(applied.blockNetworkLoads)
    assertTrue(applied.noCache)
    assertTrue(applied.blockMixedContent)
    assertFalse(applied.safeBrowsingEnabled)
    assertTrue(target.cookiesDisabled)
    assertTrue(target.serviceWorkersDisabled)
    assertEquals(WebDocument.StartScript, target.documentStartScript)
    assertEquals(setOf("*"), target.documentStartOrigins)

    pool.release(renderer)
    pool.close()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun poolCapsActiveViewsAtTwoResetsOnReleaseAndReusesThem() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(AndroidWebViewHardening.ANDROID_POOL_CAPACITY) {
      created += 1
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(target)
    }

    assertEquals(2, pool.capacity)

    val first = pool.acquire()
    val second = pool.acquire()
    assertEquals(2, created)

    first.load(WebPage("<html></html>", AllowedWebImages.Empty), javaScriptRequested = true)
    assertTrue(first.javaScriptEnabled)

    val thirdDeferred = async { pool.acquire() }
    runCurrent()
    assertFalse(thirdDeferred.isCompleted)

    pool.release(first)
    runCurrent()
    assertTrue(thirdDeferred.isCompleted)

    val third = thirdDeferred.await()
    assertSame(first, third)
    assertEquals(2, created)
    assertFalse(third.javaScriptEnabled)
    assertEquals(1, third.resetCount)

    pool.release(second)
    pool.release(third)
    pool.close()
    assertTrue(first.destroyed)
    assertTrue(second.destroyed)
  }

  @Test
  fun poolReleasesPermitWhenCreationFailsAndDestroysInUseOnLateRelease() = runTest {
    var attempts = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      attempts += 1
      if (attempts == 1) error("WebView init failed")
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(target)
    }

    assertFailsWith<IllegalStateException> { pool.acquire() }

    val renderer = pool.acquire()
    pool.close()
    assertFalse(renderer.destroyed)

    pool.release(renderer)
    assertTrue(renderer.destroyed)
    assertFailsWith<IllegalStateException> { pool.acquire() }
  }

  @Test
  fun useRendererReleasesEvenWhenBlockThrows() = runTest {
    val pool = BoundedWebRendererPool(capacity = 1) {
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(target)
    }

    assertFailsWith<IllegalArgumentException> {
      pool.useRenderer { throw IllegalArgumentException("boom") }
    }

    val next = pool.acquire()
    assertEquals(1, next.resetCount)
    pool.release(next)
    pool.close()
  }

  @Test
  fun useRendererKeepsWhatWasDrawnWhenTheRendererCannotBeReset() = runTest {
    val pool = BoundedWebRendererPool(capacity = 1) {
      PooledTestRenderer(RecordingHardeningTarget(), failOnReset = true)
    }

    assertEquals("drawn", pool.useRenderer { "drawn" })
  }

  @Test
  fun releaseStillFreesPermitAndDestroysRendererWhenResetThrows() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      created += 1
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(target, failOnReset = created == 1)
    }

    val first = pool.acquire()
    assertFailsWith<IllegalStateException> { pool.release(first) }
    assertTrue(first.destroyed)

    val second = pool.acquire()
    assertEquals(2, created)
    pool.release(second)
    pool.close()
  }

  @Test
  fun releasePreservesResetExceptionWhenDestroyAlsoThrows() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      created += 1
      val target = RecordingHardeningTarget()
      AndroidWebViewHardening.applyTo(target)
      PooledTestRenderer(
        target = target,
        failOnReset = created == 1,
        failOnDestroy = created == 1,
      )
    }

    val first = pool.acquire()
    val caught = assertFailsWith<IllegalStateException> { pool.release(first) }
    assertEquals("reset failed", caught.message)
    assertEquals(1, caught.suppressedExceptions.size)
    assertEquals("destroy failed", caught.suppressedExceptions.single().message)

    val second = pool.acquire()
    assertEquals(2, created)
    pool.release(second)
    pool.close()
  }

  @Test
  fun discardDestroysRendererFreesPermitAndSkipsReset() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      created += 1
      PooledTestRenderer(RecordingHardeningTarget())
    }

    val first = pool.acquire()
    pool.discard(first)
    assertTrue(first.destroyed)
    assertEquals(0, first.resetCount)

    pool.discard(first)
    assertEquals(0, first.resetCount)

    val second = pool.acquire()
    assertEquals(2, created)
    assertTrue(second !== first)
    pool.release(second)
    pool.discard(second)
    assertEquals(1, second.resetCount)
    assertTrue(!second.destroyed)
    pool.close()
  }

  @Test
  fun discardAfterCloseDestroysInUseRendererAndFreesPermit() = runTest {
    val pool = BoundedWebRendererPool(capacity = 1) {
      PooledTestRenderer(RecordingHardeningTarget())
    }

    val active = pool.acquire()
    pool.close()
    assertTrue(!active.destroyed)

    pool.discard(active)
    assertTrue(active.destroyed)
    assertEquals(0, active.resetCount)
  }

  @Test
  fun discardFreesPermitWhenDestroyThrows() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(capacity = 1) {
      created += 1
      PooledTestRenderer(RecordingHardeningTarget(), failOnDestroy = created == 1)
    }

    val first = pool.acquire()
    assertFailsWith<IllegalStateException> { pool.discard(first) }
    assertTrue(first.destroyed)

    val second = pool.acquire()
    assertEquals(2, created)
    pool.release(second)
    pool.close()
  }

  @Test
  fun modeAwarePoolReusesMatchingModeEvictsStaleAndAvoidsMixedModePingPong() = runTest {
    var created = 0
    val pool = BoundedWebRendererPool(
      capacity = 2,
      matches = { renderer, dark -> renderer.dark == dark },
    ) { dark ->
      created += 1
      PooledTestRenderer(RecordingHardeningTarget(), dark = dark)
    }

    val firstLight = pool.acquire(dark = false)
    assertTrue(!firstLight.dark)
    pool.release(firstLight)

    val reusedLight = pool.acquire(dark = false)
    assertTrue(reusedLight === firstLight)
    pool.release(reusedLight)

    val firstDark = pool.acquire(dark = true)
    assertTrue(firstDark.dark)
    assertTrue(firstLight.destroyed)
    assertEquals(2, created)

    val concurrentLight = pool.acquire(dark = false)
    assertTrue(!concurrentLight.dark)
    assertTrue(!firstDark.destroyed)
    assertEquals(3, created)

    pool.release(firstDark)
    pool.release(concurrentLight)
    pool.close()
  }

  @Test
  fun processDeadProxySuspendsAndRestoresOnlyWhenInstalled() = runTest {
    var installCount = 0
    var clearCount = 0
    val proxy = ProcessDeadProxy(installer = {
      installCount++
      true
    })

    assertTrue(
      proxy.suspendForSignIn {
        clearCount++
        true
      },
    )
    assertEquals(0, clearCount)
    assertTrue(proxy.resumeAfterSignIn())
    assertEquals(0, installCount)

    assertTrue(proxy.ensureInstalled())
    assertEquals(1, installCount)

    assertTrue(
      proxy.suspendForSignIn {
        clearCount++
        true
      },
    )
    assertEquals(1, clearCount)

    assertTrue(proxy.resumeAfterSignIn())
    assertEquals(2, installCount)
  }

  @Test
  fun signInGuardRefusesProxyDuringSignInAndRestoresCookiesAndProxyAfter() = runTest {
    var installCount = 0
    var clearCount = 0
    var acceptCookies = false
    val proxy = ProcessDeadProxy(installer = {
      installCount++
      true
    })
    val guard = InteractiveSignInWebViewGuard(
      deadProxy = proxy,
      clearProxy = {
        clearCount++
        true
      },
      setAcceptCookies = { acceptCookies = it },
    )
    val allowedGate = object : JavaScriptGate {
      override suspend fun evaluate(): JavaScriptGateDecision =
        JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
    }

    assertTrue(proxy.ensureInstalled())
    assertEquals(1, installCount)
    assertFalse(acceptCookies)

    val lease = requireNotNull(guard.enter())
    assertTrue(guard.isActive)
    assertTrue(acceptCookies)
    assertEquals(1, clearCount)

    assertFalse(proxy.ensureInstalled())
    assertEquals(1, installCount)
    assertEquals(
      JavaScriptGateDecision(JavaScriptGateStatus.ProbeFailed),
      evaluateEffectiveJavaScriptDecision(allowedGate, proxy),
    )
    assertEquals(1, installCount)

    lease.release()
    assertFalse(guard.isActive)
    assertFalse(acceptCookies)
    assertEquals(2, installCount)

    assertTrue(proxy.ensureInstalled())
    assertEquals(2, installCount)
    assertEquals(
      JavaScriptGateDecision(JavaScriptGateStatus.Allowed),
      evaluateEffectiveJavaScriptDecision(allowedGate, proxy),
    )
  }

  @Test
  fun signInGuardInstallsDeferredProxyWhenRendererAppearsDuringSignIn() = runTest {
    var installCount = 0
    var clearCount = 0
    var acceptCookies = false
    val proxy = ProcessDeadProxy(installer = {
      installCount++
      true
    })
    val guard = InteractiveSignInWebViewGuard(
      deadProxy = proxy,
      clearProxy = {
        clearCount++
        true
      },
      setAcceptCookies = { acceptCookies = it },
    )

    val lease = requireNotNull(guard.enter())
    assertEquals(0, clearCount)
    assertTrue(acceptCookies)

    assertFalse(proxy.ensureInstalled())
    assertEquals(0, installCount)

    lease.release()
    assertFalse(acceptCookies)
    assertEquals(1, installCount)
    assertTrue(proxy.ensureInstalled())
    assertEquals(1, installCount)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun cancelDuringClearLeavesProxyUninstalledSoEnsureInstalledReinstallsIt() = runTest {
    var installCount = 0
    var acceptCookies = false
    val clearStarted = CompletableDeferred<Unit>()
    val finishClear = CompletableDeferred<Boolean>()
    val proxy = ProcessDeadProxy(installer = {
      installCount++
      true
    })
    val guard = InteractiveSignInWebViewGuard(
      deadProxy = proxy,
      clearProxy = {
        clearStarted.complete(Unit)
        finishClear.await()
      },
      setAcceptCookies = { acceptCookies = it },
    )

    assertTrue(proxy.ensureInstalled())
    assertEquals(1, installCount)

    val enterJob = launch { guard.enter() }
    runCurrent()
    clearStarted.await()

    enterJob.cancel()
    enterJob.join()

    assertFalse(guard.isActive)
    assertFalse(acceptCookies)
    assertTrue(proxy.ensureInstalled())
    assertEquals(2, installCount)
  }

  @Test
  fun nestedSignInLeasesSuspendAndRestoreOnceAndGuardHardenedCookies() = runTest {
    var installCount = 0
    var clearCount = 0
    var acceptCookies = true
    var thirdPartyDisabledCount = 0
    val proxy = ProcessDeadProxy(installer = {
      installCount++
      true
    })
    val guard = InteractiveSignInWebViewGuard(
      deadProxy = proxy,
      clearProxy = {
        clearCount++
        true
      },
      setAcceptCookies = { acceptCookies = it },
    )

    guard.disableCookiesForHardenedView { thirdPartyDisabledCount++ }
    assertFalse(acceptCookies)
    assertEquals(1, thirdPartyDisabledCount)

    assertTrue(proxy.ensureInstalled())
    assertEquals(1, installCount)

    val first = requireNotNull(guard.enter())
    val second = requireNotNull(guard.enter())
    assertEquals(1, clearCount)
    assertTrue(guard.isActive)
    assertTrue(acceptCookies)

    guard.disableCookiesForHardenedView { thirdPartyDisabledCount++ }
    assertTrue(acceptCookies)
    assertEquals(2, thirdPartyDisabledCount)

    first.release()
    assertTrue(guard.isActive)
    assertTrue(acceptCookies)
    assertEquals(1, installCount)

    second.release()
    assertFalse(guard.isActive)
    assertFalse(acceptCookies)
    assertEquals(2, installCount)
  }
}

private class RecordingHardeningTarget : WebViewHardeningTarget {
  var appliedSettings: HardenedWebViewSettings? = null
  var javaScriptEnabled: Boolean = true
  var cookiesDisabled: Boolean = false
  var serviceWorkersDisabled: Boolean = false
  var documentStartScript: String? = null
  var documentStartOrigins: Set<String>? = null

  override fun applySettings(settings: HardenedWebViewSettings) {
    appliedSettings = settings
    javaScriptEnabled = settings.javaScriptEnabled
  }

  override fun disableCookies() {
    cookiesDisabled = true
  }

  override fun disableServiceWorkers() {
    serviceWorkersDisabled = true
  }

  override fun installDocumentStartScript(script: String, allowedOrigins: Set<String>) {
    documentStartScript = script
    documentStartOrigins = allowedOrigins
  }
}

private class PooledTestRenderer(
  val target: RecordingHardeningTarget,
  val dark: Boolean = false,
  private val failOnReset: Boolean = false,
  private val failOnDestroy: Boolean = false,
) : WebRenderer {
  var resetCount: Int = 0
  var destroyed: Boolean = false

  override val javaScriptEnabled: Boolean
    get() = target.javaScriptEnabled

  override suspend fun load(page: WebPage, javaScriptRequested: Boolean, onLinkTap: ((String) -> Unit)?) {
    target.javaScriptEnabled = javaScriptRequested
  }

  override suspend fun reset() {
    resetCount += 1
    if (failOnReset) error("reset failed")
    target.javaScriptEnabled = false
  }

  override suspend fun destroy() {
    destroyed = true
    if (failOnDestroy) error("destroy failed")
  }
}
