package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.runtime.staticCompositionLocalOf

internal fun interface SectionMoveAnchor {
  val reveal: SectionReveal get() = SectionReveal.Immediate

  fun moving(fromPx: Int): SectionMove

  companion object {
    val Unanchored = SectionMoveAnchor { fromPx -> SectionMove(fromPx) }
  }
}

internal class SectionMove(
  val fromPx: Int,
  private val onHeightChange: (changePx: Int) -> Unit = {},
  private val onEnd: (SectionMove) -> Unit = {},
) {
  var shownPx = fromPx
    private set
  var ended = false
    private set

  val hasMoved: Boolean get() = shownPx != fromPx

  fun show(heightPx: Int) {
    if (ended || heightPx == shownPx) return
    onHeightChange(heightPx - shownPx)
    shownPx = heightPx
  }

  fun end() {
    if (ended) return
    ended = true
    onEnd(this)
  }
}

internal class SectionMoving(var anchor: SectionMoveAnchor = SectionMoveAnchor.Unanchored) {
  private var current: SectionMove? = null

  val active: Boolean get() = current?.ended == false

  fun start(fromPx: Int): SectionMove {
    end()
    return anchor.moving(fromPx).also { current = it }
  }

  fun show(heightPx: Int) {
    current?.show(heightPx)
  }

  fun endOnceMoved() {
    if (current?.hasMoved == true) end()
  }

  fun end() {
    current?.end()
    current = null
  }
}

internal val LocalSectionMoveAnchor = staticCompositionLocalOf { SectionMoveAnchor.Unanchored }
