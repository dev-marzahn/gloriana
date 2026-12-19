package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SnapshotHeightSettlerTest {
  @Test
  fun `scales positive CSS content height by density`() {
    assertEquals(
      360,
      SnapshotHeightSettler.resolveContentHeight(contentHeightCss = 180, density = 2f, fallbackHeightPx = 32).px,
    )
    assertEquals(
      15,
      SnapshotHeightSettler.resolveContentHeight(contentHeightCss = 10, density = 1.5f, fallbackHeightPx = 32).px,
    )
  }

  @Test
  fun `a page that reports its height a few frames after loading is measured, not drawn at one line`() = runTest {
    val reports = ArrayDeque(listOf(0, 0, 0, 120))
    var framesWaited = 0

    val height = SnapshotHeightSettler.settleContentHeight(
      contentHeightCss = { reports.removeFirstOrNull() ?: 120 },
      nextFrame = { framesWaited++ },
      density = 2f,
      fallbackHeightPx = 32,
    )

    assertEquals(240, height.px)
    assertTrue(height.measured)
    assertEquals(3, framesWaited)
  }

  @Test
  fun `a page that never reports a height falls back after a bounded number of drawn frames`() = runTest {
    var framesWaited = 0

    val height = SnapshotHeightSettler.settleContentHeight(
      contentHeightCss = { 0 },
      nextFrame = { framesWaited++ },
      density = 2f,
      fallbackHeightPx = 32,
    )

    assertEquals(32, height.px)
    assertTrue(framesWaited in 1..60)
  }

  @Test
  fun `a snapshot drawn at the fallback height is never cached, so the next draw renders it again`() = runTest {
    val cache = SnapshotCache(maxBytes = 1_000_000L)
    val key = SnapshotKey("hash", textColorArgb = 0)
    val environment = SnapshotEnvironment(
      theme = testSnapshotTheme(dark = false, linkColorArgb = 0),
      fontSizeCssPx = 16f,
      density = 2f,
      widthPx = 10,
      loadImages = false,
    )
    val height = SnapshotHeightSettler.settleContentHeight(
      contentHeightCss = { 0 },
      nextFrame = {},
      density = 2f,
      fallbackHeightPx = 32,
    )
    val drawn = SnapshotBitmap(
      image = ImageBitmap(10, height.px),
      widthPx = 10,
      heightPx = height.px,
      contentHeightPx = height.px,
      heightMeasured = height.measured,
    )

    cache.put(key, environment, drawn)

    assertNull(cache.get(key, environment))
  }

  @Test
  fun `falls back to fallbackHeightPx when page reports zero height`() {
    assertEquals(
      32,
      SnapshotHeightSettler.resolveContentHeight(contentHeightCss = 0, density = 2f, fallbackHeightPx = 32).px,
    )
  }
}
