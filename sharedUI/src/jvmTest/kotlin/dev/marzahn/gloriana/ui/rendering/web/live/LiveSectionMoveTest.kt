package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class LiveSectionMoveTest {
  private class Opening {
    val page = LivePageHeight(initial = 300, limit = 12_288, toggles = null)
    val shown = mutableListOf<Int>()
    val move = SectionMove(300, onHeightChange = { shown += it })
    val section = LiveSectionMove(page, move, toggles = null, close = null)
    val resizes = mutableListOf<Pair<Int, Int>>()

    fun frame(pagePx: Int): Boolean = section.frame(elapsedMs = 0, pagePx = pagePx) { heightPx ->
      resizes += heightPx to move.shownPx
    }
  }

  @Test
  fun `a taller page is shown only once the browser has drawn it`() {
    val opening = Opening()

    opening.frame(pagePx = 500)
    val beforeDrawn = opening.section.shownPx
    val awaited = opening.section.heightToAwait()
    opening.section.drawn(500)
    opening.frame(pagePx = 500)

    assertEquals(300, beforeDrawn)
    assertEquals(500, awaited)
    assertEquals(500, opening.section.shownPx)
    assertEquals(listOf(200), opening.shown)
  }

  @Test
  fun `the frame is resized before the list is told it grew`() {
    val opening = Opening()

    opening.frame(pagePx = 500)
    opening.section.heightToAwait()
    opening.section.drawn(500)
    opening.frame(pagePx = 500)

    assertEquals(listOf(500 to 300), opening.resizes)
  }

  @Test
  fun `a height already awaited is not awaited twice`() {
    val opening = Opening()

    opening.frame(pagePx = 500)
    opening.section.heightToAwait()
    opening.frame(pagePx = 500)

    assertNull(opening.section.heightToAwait())
  }

  @Test
  fun `a move ends once the toggle is drawn and the page has stood still for a frame`() {
    val opening = Opening()

    opening.frame(pagePx = 500)
    opening.section.heightToAwait()
    opening.section.drawn(500)
    val beforeToggleDrawn = opening.frame(pagePx = 500)
    opening.section.toggleDrawn()
    val afterToggleDrawn = opening.frame(pagePx = 500)

    assertTrue(beforeToggleDrawn)
    assertFalse(afterToggleDrawn)
    assertTrue(opening.move.ended)
  }

  @Test
  fun `a move does not end while the page still shows less than it measures`() {
    val opening = Opening()
    opening.section.toggleDrawn()

    opening.frame(pagePx = 500)
    val going = opening.frame(pagePx = 500)

    assertTrue(going)
    assertFalse(opening.move.ended)
  }

  @Test
  fun `a move whose drawing is never confirmed ends at its deadline`() {
    val page = LivePageHeight(initial = 300, limit = 12_288, toggles = null)
    val move = SectionMove(300)
    val window = 200.milliseconds
    val section = LiveSectionMove(page, move, SectionToggles(window), close = null)
    section.frame(elapsedMs = 0, pagePx = 500) {}
    section.heightToAwait()

    val atTheWindowsEnd = section.frame(elapsedMs = window.inWholeMilliseconds, pagePx = 500) {}
    val aMinuteLater = section.frame(elapsedMs = 1.minutes.inWholeMilliseconds, pagePx = 500) {}

    assertTrue(atTheWindowsEnd)
    assertFalse(aMinuteLater)
    assertTrue(move.ended)
  }

  @Test
  fun `a close is shown along its curve and not by the taller page the browser still reports`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = null)
    val move = SectionMove(400)
    val close = page.close(closedPagePx = 100, easing = linear, move = move)
    val section = LiveSectionMove(page, move, toggles = null, close = close)

    section.frame(elapsedMs = 100, pagePx = 400) {}

    assertEquals(250, move.shownPx)
  }

  @Test
  fun `closing a section taller than the height cap never shows the page shorter than it closes to`() {
    val limit = 12_288
    val page = LivePageHeight(initial = limit, limit = limit, toggles = null)
    val move = SectionMove(limit)
    val closedPx = 600
    val close = page.close(closedPagePx = closedPx, easing = linear, move = move)
    val section = LiveSectionMove(page, move, toggles = null, close = close)
    val resizes = mutableListOf<Int>()

    for (elapsedMs in 0L..200L step 16) section.frame(elapsedMs, pagePx = limit) { resizes += it }
    section.toggleDrawn()
    section.frame(elapsedMs = 216, pagePx = closedPx) { resizes += it }
    section.frame(elapsedMs = 232, pagePx = closedPx) { resizes += it }

    assertTrue(move.ended)
    assertTrue(resizes.all { it >= closedPx }, "resized to ${resizes.min()}")
    assertEquals(closedPx, resizes.last())
  }

  @Test
  fun `an instant close holds until the browser reports the closed page, so the open height never comes back`() {
    val page = LivePageHeight(initial = 400, limit = 12_288, toggles = null)
    val move = SectionMove(400)
    val close = page.close(closedPagePx = 100, easing = null, move = move)
    val section = LiveSectionMove(page, move, toggles = null, close = close)

    section.frame(elapsedMs = 0, pagePx = 400) {}
    section.toggleDrawn()
    section.frame(elapsedMs = 16, pagePx = 400) {}
    section.frame(elapsedMs = 32, pagePx = 400) {}
    val endedOnTheOpenPage = move.ended
    section.frame(elapsedMs = 48, pagePx = 100) {}
    section.frame(elapsedMs = 64, pagePx = 100) {}

    assertFalse(endedOnTheOpenPage)
    assertTrue(move.ended)
    assertEquals(100, page.current)
  }

  @Test
  fun `a repeated intermediate extent does not release a closed height`() {
    val page = LivePageHeight(400, 12_288, null)
    val move = SectionMove(400)
    val close = page.close(100, null, move)
    val section = LiveSectionMove(page, move, null, close)
    section.frame(0, 400) {}
    section.toggleDrawn()
    section.frame(16, 250) {}
    section.frame(32, 250) {}
    assertFalse(move.ended)
    section.frame(48, 100) {}
    section.frame(64, 100) {}
    assertTrue(move.ended)
  }

  @Test
  fun `an unchanged closed extent settles after the toggle draws`() {
    val page = LivePageHeight(400, 12_288, null)
    val move = SectionMove(400)
    val close = page.close(400, null, move)
    val section = LiveSectionMove(page, move, null, close)
    section.frame(0, 400) {}
    section.toggleDrawn()
    section.frame(16, 400) {}
    section.frame(32, 400) {}
    assertTrue(move.ended)
  }

  private val linear = CssEasing(durationMs = 200, stops = listOf(0f, 1f))
}
