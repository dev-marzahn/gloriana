package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import kotlin.time.Duration.Companion.milliseconds

internal class LiveSectionMove(
  private val bounds: LivePageHeight,
  private val move: SectionMove,
  private val toggles: SectionToggles?,
  private val close: LiveClose?,
) {
  private var toggleDrawn = false
  private var drawnPx = bounds.current
  private var awaitedPx: Int? = null
  private var lastPagePx: Int? = null
  private val deadlines = toggles.moveDeadlines

  val shownPx: Int get() = minOf(bounds.current, drawnPx)

  val ended: Boolean get() = move.ended

  fun toggleDrawn() {
    toggleDrawn = true
  }

  fun heightToAwait(): Int? = bounds.current.takeIf { it > drawnPx && awaitedPx == null }?.also { awaitedPx = it }

  fun drawn(heightPx: Int) {
    drawnPx = maxOf(drawnPx, heightPx)
    if (awaitedPx == heightPx) awaitedPx = null
  }

  fun frame(elapsedMs: Long, pagePx: Int?, resize: (heightPx: Int) -> Unit): Boolean {
    deadlines.endIfOverdue(move, elapsedMs.milliseconds)
    if (!move.ended) follow(elapsedMs, pagePx, resize)
    return !move.ended
  }

  private fun follow(elapsedMs: Long, pagePx: Int?, resize: (heightPx: Int) -> Unit) {
    val curving = close?.step(elapsedMs) == true
    if (!curving && pagePx != null) bounds.follow(pagePx)
    drawnPx = minOf(drawnPx, bounds.current)
    if (shownPx != move.shownPx) resize(shownPx)
    move.show(shownPx)
    val pageStill = pagePx == lastPagePx
    lastPagePx = pagePx
    val settled = toggleDrawn && pageStill && toggles?.moving != true
    val reachedTarget = close == null || bounds.atClosedHeight(pagePx)
    if (settled && reachedTarget && shownPx == bounds.current) move.end()
  }
}
