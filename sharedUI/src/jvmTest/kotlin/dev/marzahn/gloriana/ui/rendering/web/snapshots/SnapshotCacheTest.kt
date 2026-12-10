package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SnapshotCacheTest {
  private val lightTheme = SnapshotTheme(dark = false, linkColorArgb = 0xFF93405A.toInt())
  private val darkTheme = SnapshotTheme(dark = true, linkColorArgb = 0xFFEBA8BC.toInt())
  private val charTextColor = 0xFF1F1A17.toInt()
  private val userTextColor = 0xFF2B2420.toInt()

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
  fun `replacing an existing key updates byte usage accurately`() = runTest {
    val cache = SnapshotCache(maxBytes = 1_000L)
    val key = SnapshotKey("hash-1", charTextColor)
    val small = fakeBitmap(widthPx = 10, heightPx = 8)
    val larger = fakeBitmap(widthPx = 10, heightPx = 18)

    assertTrue(cache.put(key, baseEnv, small))
    assertEquals(320L, cache.usedBytes())

    assertTrue(cache.put(key, baseEnv, larger))
    assertEquals(720L, cache.usedBytes())
    assertEquals(1, cache.entryCount())
    assertSame(larger, cache.get(key, baseEnv))
  }

  @Test
  fun `entries with different bubble text colours stay cached under one environment`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val charKey = SnapshotKey("hash-shared", charTextColor)
    val userKey = SnapshotKey("hash-shared", userTextColor)
    val charBitmap = fakeBitmap(widthPx = 10, heightPx = 10)
    val userBitmap = fakeBitmap(widthPx = 10, heightPx = 12)

    assertTrue(cache.put(charKey, baseEnv, charBitmap))
    assertTrue(cache.put(userKey, baseEnv, userBitmap))

    assertEquals(2, cache.entryCount())
    assertSame(charBitmap, cache.get(charKey, baseEnv))
    assertSame(userBitmap, cache.get(userKey, baseEnv))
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
  fun `font size change drops the cache`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val key = SnapshotKey("hash-font", charTextColor)
    val bitmap = fakeBitmap(widthPx = 10, heightPx = 18)

    assertTrue(cache.put(key, baseEnv, bitmap))
    val largerFontEnv = baseEnv.copy(fontSizeCssPx = 20f)
    assertNull(cache.get(key, largerFontEnv))
    assertEquals(0, cache.entryCount())
    assertEquals(0L, cache.usedBytes())
    assertNull(cache.lastKnownHeightPx("hash-font", largerFontEnv))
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
  fun `loadImages change drops the cache and remembered heights both ways`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val key = SnapshotKey("hash-images", charTextColor)
    val brokenBitmap = fakeBitmap(widthPx = 10, heightPx = 20)
    val loadedBitmap = fakeBitmap(widthPx = 10, heightPx = 60)

    assertTrue(cache.put(key, baseEnv, brokenBitmap))
    assertEquals(20, cache.lastKnownHeightPx("hash-images", baseEnv))

    val imagesOnEnv = baseEnv.copy(loadImages = true)
    assertNull(cache.get(key, imagesOnEnv))
    assertEquals(0, cache.entryCount())
    assertEquals(0L, cache.usedBytes())
    assertNull(cache.lastKnownHeightPx("hash-images", imagesOnEnv))

    assertTrue(cache.put(key, imagesOnEnv, loadedBitmap))
    assertFalse(cache.put(key, baseEnv, brokenBitmap))
    assertSame(loadedBitmap, cache.get(key, imagesOnEnv))

    assertNull(cache.get(key, baseEnv))
    assertEquals(0, cache.entryCount())
    assertEquals(0L, cache.usedBytes())
    assertNull(cache.lastKnownHeightPx("hash-images", baseEnv))
  }

  @Test
  fun `put ignores stale renders from a previous environment`() = runTest {
    val cache = SnapshotCache(maxBytes = 10_000L)
    val k1 = SnapshotKey("hash-1", charTextColor)
    val k2 = SnapshotKey("hash-2", charTextColor)
    val darkEnv = baseEnv.copy(theme = darkTheme)
    val staleLight = fakeBitmap(widthPx = 10, heightPx = 10)
    val freshDark = fakeBitmap(widthPx = 10, heightPx = 12)

    assertTrue(cache.put(k2, darkEnv, freshDark))
    assertFalse(cache.put(k1, baseEnv, staleLight))

    assertSame(freshDark, cache.get(k2, darkEnv))
    assertNull(cache.get(k1, darkEnv))
    assertEquals(480L, cache.usedBytes())
  }

  @Test
  fun `budget constants match Android quarter of memoryClass and desktop 256 MiB`() {
    assertEquals(48L * 1_024L * 1_024L, SnapshotConstants.androidBudgetBytes(192))
    assertEquals(64L * 1_024L * 1_024L, SnapshotConstants.androidBudgetBytes(256))
    assertEquals(256L * 1_024L * 1_024L, SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES)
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
