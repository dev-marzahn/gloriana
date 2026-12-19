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
    val close = page.close(shrinkPx = 300, easing = linear, move = move)
    val section = LiveSectionMove(page, move, toggles = null, close = close)

    section.frame(elapsedMs = 100, pagePx = 400) {}

    assertEquals(250, move.shownPx)
  }

  private val linear = CssEasing(durationMs = 200, stops = listOf(0f, 1f))
}
