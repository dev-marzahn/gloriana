package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class LivePageHeightTest {
  private val clock = TestTimeSource()
  private val toggles = SectionToggles(window = 1000.milliseconds, clock = clock)

  @Test
  fun `a viewport plus one line stops growing and still responds to a collapse`() {
    val page = LivePageHeight(initial = 100, limit = 12_288, toggles = toggles)
    repeat(10) { page.follow(page.current + 24) }
    val settled = page.current
    assertEquals(100 + 4 * 24, settled)
    repeat(10) { page.follow(page.current + 24) }
    assertEquals(settled, page.current)
    page.follow(48)
    assertEquals(48, page.current)
  }

  @Test
  fun `while a toggled section moves the height follows every frame, repeated steps too, and settles where the page does`() {
    val page = LivePageHeight(initial = 100, limit = 12_288, toggles = toggles)
    val growingFrames = listOf(104, 116, 128, 150, 172, 194, 207, 211, 212)

    toggles.toggled()
    clock += 400.milliseconds
    val resizes = growingFrames.count { page.follow(it) }
    val settledFrameResizes = page.follow(212)

    assertEquals(growingFrames.size, resizes)
    assertFalse(settledFrameResizes)
    assertEquals(212, page.current)
  }

  @Test
  fun `while a toggled section moves a closing page follows every frame down`() {
    val page = LivePageHeight(initial = 212, limit = 12_288, toggles = toggles)
    val frames = listOf(200, 180, 160, 140, 120, 104, 100)

    toggles.toggled()
    val resizes = frames.count { page.follow(it) }

    assertEquals(frames.size, resizes)
    assertEquals(100, page.current)
  }

  @Test
  fun `while a toggled section moves a page growing with its viewport is held after the same passes as at rest`() {
    val page = LivePageHeight(initial = 100, limit = 12_288, toggles = toggles)

    toggles.toggled()
    clock += 100.milliseconds
    repeat(40) { page.follow(page.current + 24) }

    assertEquals(100 + 4 * 24, page.current)
  }

  @Test
  fun `once the section motion is over a page growing with its viewport is held again`() {
    val page = LivePageHeight(initial = 100, limit = 12_288, toggles = toggles)

    toggles.toggled()
    clock += 1001.milliseconds
    repeat(10) { page.follow(page.current + 24) }

    assertEquals(100 + 4 * 24, page.current)
  }

  @Test
  fun `the motion window lasts as long as the spatial motion and does not open under reduced motion`() {
    val easing = CssEasing(durationMs = 350, stops = listOf(0f, 1f))
    val moving = SectionToggles.of(SectionMotion(spatial = easing, effects = easing), clock)
    val reduced = SectionToggles.of(motion = null, clock)

    moving.toggled()
    reduced.toggled()
    clock += 349.milliseconds
    val movingDuringMotion = moving.moving
    clock += 1.milliseconds

    assertTrue(movingDuringMotion)
    assertFalse(moving.moving)
    assertFalse(reduced.moving)
  }
}
