package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
