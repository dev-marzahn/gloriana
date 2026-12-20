package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SnapshotCacheTest {
  private val lightTheme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF93405A.toInt())
  private val darkTheme = testSnapshotTheme(dark = true, linkColorArgb = 0xFFEBA8BC.toInt())
  private val charTextColor = 0xFF1F1A17.toInt()

  private val baseEnv = SnapshotEnvironment(
    theme = lightTheme,
    fontSizeCssPx = 16f,
    density = 2f,
    widthPx = 600,
    loadImages = false,
  )

  private fun fakeBitmap(widthPx: Int = 10, heightPx: Int = 10): SnapshotBitmap =
    SnapshotBitmap(
      image = ImageBitmap(widthPx, heightPx),
      widthPx = widthPx,
      heightPx = heightPx,
      contentHeightPx = heightPx,
    )

  @Test
  fun `cache evicts least recently used entries to stay within byte budget`() = runTest {
    val cache = SnapshotCache(maxBytes = 1_000L)
    val k1 = SnapshotKey("hash-1", charTextColor)
    val k2 = SnapshotKey("hash-2", charTextColor)
    val k3 = SnapshotKey("hash-3", charTextColor)
    val b1 = fakeBitmap(widthPx = 10, heightPx = 10)
    val b2 = fakeBitmap(widthPx = 10, heightPx = 10)
    val b3 = fakeBitmap(widthPx = 10, heightPx = 10)

    assertTrue(cache.put(k1, baseEnv, b1))
    assertTrue(cache.put(k2, baseEnv, b2))
    assertEquals(800L, cache.usedBytes())

    assertSame(b1, cache.get(k1, baseEnv))

    assertTrue(cache.put(k3, baseEnv, b3))
    assertTrue(cache.usedBytes() <= cache.maxBytes)
    assertEquals(800L, cache.usedBytes())
    assertEquals(2, cache.entryCount())
    assertSame(b1, cache.get(k1, baseEnv))
    assertNull(cache.get(k2, baseEnv))
    assertSame(b3, cache.get(k3, baseEnv))
  }

  @Test
  fun `oversized snapshot is not cached and leaves existing entries intact`() = runTest {
    val cache = SnapshotCache(maxBytes = 1_000L)
    val k1 = SnapshotKey("hash-1", charTextColor)
    val hugeKey = SnapshotKey("hash-huge", charTextColor)
    val b1 = fakeBitmap(widthPx = 10, heightPx = 10)
    val huge = fakeBitmap(widthPx = 10, heightPx = 50)

    assertTrue(cache.put(k1, baseEnv, b1))
    assertFalse(cache.put(hugeKey, baseEnv, huge))

    assertEquals(400L, cache.usedBytes())
    assertEquals(1, cache.entryCount())
    assertSame(b1, cache.get(k1, baseEnv))
    assertNull(cache.get(hugeKey, baseEnv))
    assertEquals(50, cache.lastKnownHeightPx("hash-huge", baseEnv))
  }

  @Test
  fun `theme change drops the cache`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val key = SnapshotKey("hash-theme", charTextColor)
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 22)

    assertTrue(cache.put(key, baseEnv, bitmap))
    assertNotNull(cache.get(key, baseEnv))

    val darkEnv = baseEnv.copy(theme = darkTheme)
    assertNull(cache.get(key, darkEnv))
    assertEquals(0, cache.entryCount())
    assertEquals(0L, cache.usedBytes())
    assertEquals(22, cache.lastKnownHeightPx("hash-theme", darkEnv))
  }

  @Test
  fun `width change drops the cache`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val key = SnapshotKey("hash-width", charTextColor)
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 24)

    assertTrue(cache.put(key, baseEnv, bitmap))
    val widerEnv = baseEnv.copy(widthPx = 900)
    assertNull(cache.get(key, widerEnv))
    assertEquals(0, cache.entryCount())
    assertEquals(0L, cache.usedBytes())
    assertNull(cache.lastKnownHeightPx("hash-width", widerEnv))
  }

  @Test
  fun `concurrent callers share one in-flight render even when the bitmap exceeds the cache budget`() = runTest {
    val cache = SnapshotCache(maxBytes = 100L)
    val key = SnapshotKey("hash-oversized", charTextColor)
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    var renders = 0
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 50)

    val first = async(start = CoroutineStart.UNDISPATCHED) {
      cache.getOrRender(key, baseEnv) {
        renders++
        started.complete(Unit)
        release.await()
        SnapshotResult.Ready(bitmap)
      }
    }
    started.await()
    val second = async(start = CoroutineStart.UNDISPATCHED) {
      cache.getOrRender(key, baseEnv) {
        renders++
        SnapshotResult.Ready(bitmap)
      }
    }
    release.complete(Unit)

    val r1 = assertIs<SnapshotResult.Ready>(first.await())
    val r2 = assertIs<SnapshotResult.Ready>(second.await())
    assertEquals(1, renders)
    assertSame(bitmap, r1.bitmap)
    assertSame(bitmap, r2.bitmap)
    assertEquals(0, cache.entryCount())
  }

  @Test
  fun `a waiting caller renders on its own if the in-flight owner cancels`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val key = SnapshotKey("hash-cancel", charTextColor)
    val started = CompletableDeferred<Unit>()
    val gate = CompletableDeferred<Unit>()
    var renders = 0
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 10)

    val owner = launch(start = CoroutineStart.UNDISPATCHED) {
      cache.getOrRender(key, baseEnv) {
        renders++
        started.complete(Unit)
        gate.await()
        SnapshotResult.Ready(bitmap)
      }
    }
    started.await()
    val waiter = async(start = CoroutineStart.UNDISPATCHED) {
      cache.getOrRender(key, baseEnv) {
        renders++
        SnapshotResult.Ready(bitmap)
      }
    }
    owner.cancel()

    val result = assertIs<SnapshotResult.Ready>(waiter.await())
    assertEquals(2, renders)
    assertSame(bitmap, result.bitmap)
  }

  @Test
  fun `a cancelled owner still removes its in-flight slot when the mutex is contended`() = runTest {
    val inFlightMutex = Mutex()
    val cache = SnapshotCache(SnapshotCacheBudget { 10_000L }, inFlightMutex)
    val key = SnapshotKey("hash-contended-cancel", charTextColor)
    val started = CompletableDeferred<Unit>()
    val gate = CompletableDeferred<Unit>()
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 10)

    val owner = launch(start = CoroutineStart.UNDISPATCHED) {
      cache.getOrRender(key, baseEnv) {
        started.complete(Unit)
        gate.await()
        SnapshotResult.Ready(bitmap)
      }
    }
    started.await()

    inFlightMutex.lock()
    owner.cancel()
    testScheduler.runCurrent()
    inFlightMutex.unlock()
    owner.join()

    val result = withContext(Dispatchers.Default) {
      withTimeout(1.seconds) {
        cache.getOrRender(key, baseEnv) { SnapshotResult.Ready(bitmap) }
      }
    }
    assertSame(bitmap, assertIs<SnapshotResult.Ready>(result).bitmap)
  }

  @Test
  fun `a row coming into view can draw a cached picture at once, but only for the environment it was drawn in`() =
    runTest {
      val cache = SnapshotCache(maxBytes = 10_000L)
      val key = SnapshotKey("hash-now", charTextColor)
      val bitmap = fakeBitmap(widthPx = 10, heightPx = 24)

      cache.put(key, baseEnv, bitmap)
      val seen = cache.seenBeforeNow(key, baseEnv)
      cache.get(key, baseEnv.copy(widthPx = 900))

      assertSame(bitmap, seen?.bitmap)
      assertEquals(24, seen?.lastKnownHeightPx)
      assertNull(cache.seenBeforeNow(key, baseEnv))
      assertNull(cache.seenBeforeNow(key, baseEnv.copy(widthPx = 900))?.bitmap)
    }

  @Test
  fun `android budget is a quarter of memoryClass in bytes`() {
    assertEquals(48L * 1_024L * 1_024L, SnapshotConstants.androidBudgetBytes(192))
    assertEquals(64L * 1_024L * 1_024L, SnapshotConstants.androidBudgetBytes(256))
  }

  @Test
  fun `WebDocument build embeds SnapshotDocument base stylesheet in head`() {
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown("<p>Hello</p>"))
    val env = baseEnv.copy(theme = darkTheme, fontSizeCssPx = 18f)
    val css = SnapshotDocument.baseStylesheet(env, charTextColor)
    val page = WebDocument.build(parsed.tree, headStyle = css)

    assertTrue(page.html.startsWith("<!DOCTYPE html><html><head><style>"))
    assertTrue("color-scheme:dark" in page.html)
    assertTrue("font-size:18px" in page.html)
    assertTrue("</style></head><body>" in page.html)
    assertTrue("<p>Hello</p>" in page.html)
  }
}
