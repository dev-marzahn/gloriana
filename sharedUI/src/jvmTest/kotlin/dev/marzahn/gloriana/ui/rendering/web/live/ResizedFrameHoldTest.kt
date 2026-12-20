package dev.marzahn.gloriana.ui.rendering.web.live

import kotlin.test.Test
import kotlin.test.assertEquals

class ResizedFrameHoldTest {
  @Test
  fun `a frame painted before a one-off resize is held back so no stale height shows`() {
    val hold = ResizedFrameHold()

    assertEquals(listOf(true, false, true, true), listOf(false, true, false, false).map { hold.shows(it) })
  }

  @Test
  fun `while the page keeps resizing every other frame still shows so the motion never freezes`() {
    val hold = ResizedFrameHold()

    assertEquals(listOf(false, true, false, true, true), listOf(true, true, true, true, false).map { hold.shows(it) })
  }
}
