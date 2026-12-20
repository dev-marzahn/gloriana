package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class LivePageHeightTest {
  private val clock = TestTimeSource()
  private val toggles = SectionToggles(window = 1000.milliseconds, clock = clock)
  private val linear = CssEasing(durationMs = 200, stops = listOf(0f, 1f))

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
  fun `while a section moves the height follows every frame, repeated steps too, and settles where the page does`() {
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
  fun `a running close is shown along its curve whatever height the browser reports meanwhile`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val close = page.close(closedPagePx = 150, easing = linear, move = SectionMove(400))

    close.step(100)
    val tallerResizes = page.follow(400)
    val shorterResizes = page.follow(200)

    assertFalse(tallerResizes)
    assertFalse(shorterResizes)
    assertEquals(275, page.current)
  }

  @Test
  fun `after its curve a close holds out a taller page until its move ends`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val move = SectionMove(400)
    val close = page.close(closedPagePx = 150, easing = linear, move = move)

    close.step(100)
    val stillRunning = close.step(200)
    val heldOut = page.follow(450)
    move.end()
    val reopenResizes = page.follow(450)

    assertFalse(stillRunning)
    assertFalse(heldOut)
    assertTrue(reopenResizes)
    assertEquals(450, page.current)
  }

  @Test
  fun `a close ended by the next tap lets the reopened section through`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val move = SectionMove(400)
    val close = page.close(closedPagePx = 150, easing = linear, move = move)

    close.step(100)
    move.end()
    val reopenResizes = page.follow(400)

    assertFalse(close.step(150))
    assertTrue(reopenResizes)
    assertEquals(400, page.current)
  }

  @Test
  fun `a close follows the section easing from the open height to the closed one and ends with its curve`() {
    val easing = CssEasing(durationMs = 200, stops = listOf(0f, 0.8f, 1.1f, 1f))
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val close = page.close(closedPagePx = 100, easing = easing, move = SectionMove(400))

    close.step(0)
    val atStart = page.current
    close.step(100)
    val halfway = page.current
    val runningBeforeItsEnd = close.step(199)
    val runningAtItsEnd = close.step(200)

    assertEquals(400, atStart)
    assertEquals(115, halfway)
    assertTrue(runningBeforeItsEnd)
    assertFalse(runningAtItsEnd)
    assertEquals(100, page.current)
  }

  @Test
  fun `a close whose easing overshoots never goes below the closed height`() {
    val easing = CssEasing(durationMs = 200, stops = listOf(0f, 1.2f, 1f))
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val close = page.close(closedPagePx = 100, easing = easing, move = SectionMove(400))

    val heights = (0L..200L step 10).map { elapsed ->
      close.step(elapsed)
      page.current
    }

    assertEquals(100, heights.min())
  }

  @Test
  fun `while a close holds, the page surface keeps its open height so the browser keeps reporting`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val move = SectionMove(400)
    val close = page.close(closedPagePx = 100, easing = linear, move = move)

    close.step(100)
    val heldSurface = page.surfaceHeight
    move.end()

    assertEquals(400, heldSurface)
    assertEquals(page.current, page.surfaceHeight)
  }

  @Test
  fun `under reduced motion a close lands on the closed height at once`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = toggles)
    val close = page.close(closedPagePx = 100, easing = null, move = SectionMove(400))

    val running = close.step(0)

    assertEquals(100, page.current)
    assertFalse(running)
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

  @Test
  fun `a page that changes while its extent is read is read once more and ends at its last extent`() = runTest {
    var document = "100.2"
    val answer = CompletableDeferred<Unit>()
    var reads = 0
    val extent = PageExtentReads(density = 2f) {
      reads++
      val read = document
      answer.await()
      read
    }
    val followed = mutableListOf<Int>()
    val following = launch { extent.follow(followed::add) }

    testScheduler.runCurrent()
    document = "60"
    extent.request()
    extent.request()
    answer.complete(Unit)
    testScheduler.runCurrent()
    following.cancel()

    assertEquals(2, reads)
    assertEquals(listOf(201, 120), followed)
  }

  @Test
  fun `preparing a taller surface keeps the shown height until snapped`() {
    val page = LivePageHeight(initial = 200, limit = 12_288, toggles = toggles)

    page.prepareSurface(500)
    val shownWhilePreparing = page.current
    val surfaceWhilePreparing = page.surfaceHeight
    page.snapTo(500)

    assertEquals(200, shownWhilePreparing)
    assertEquals(500, surfaceWhilePreparing)
    assertEquals(500, page.current)
    assertEquals(500, page.surfaceHeight)
  }
}
