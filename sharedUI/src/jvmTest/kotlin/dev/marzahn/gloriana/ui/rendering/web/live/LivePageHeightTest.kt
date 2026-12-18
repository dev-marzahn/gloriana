package dev.marzahn.gloriana.ui.rendering.web.live

import kotlin.test.Test
import kotlin.test.assertEquals

class LivePageHeightTest {
  @Test
  fun `a viewport plus one line stops growing and still responds to a collapse`() {
    val page = LivePageHeight(initial = 100, limit = 12_288)
    repeat(10) { page.follow(page.current + 24) }
    val settled = page.current
    assertEquals(100 + 4 * 24, settled)
    repeat(10) { page.follow(page.current + 24) }
    assertEquals(settled, page.current)
    page.follow(48)
    assertEquals(48, page.current)
  }
}
