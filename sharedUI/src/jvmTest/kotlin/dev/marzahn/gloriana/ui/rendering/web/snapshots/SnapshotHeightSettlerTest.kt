package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.test.Test
import kotlin.test.assertEquals

class SnapshotHeightSettlerTest {
  @Test
  fun `scales positive CSS content height by density`() {
    assertEquals(
      360,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 180, density = 2f, fallbackHeightPx = 32),
    )
    assertEquals(
      15,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 10, density = 1.5f, fallbackHeightPx = 32),
    )
  }

  @Test
  fun `falls back to fallbackHeightPx when page reports zero height`() {
    assertEquals(
      32,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 0, density = 2f, fallbackHeightPx = 32),
    )
  }
}
