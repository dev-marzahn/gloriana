package dev.marzahn.gloriana.ui.rendering.web

import androidx.compose.runtime.staticCompositionLocalOf

internal fun interface SectionCloseAnchor {
  fun closing(fromPx: Int): SectionClose

  companion object {
    val Unanchored = SectionCloseAnchor { fromPx -> SectionClose(fromPx) }
  }
}

internal class SectionClose(
  val fromPx: Int,
  private val onHeightChange: (changePx: Int) -> Unit = {},
  private val onEnd: (SectionClose) -> Unit = {},
) {
  var shownPx = fromPx
    private set
  var ended = false
    private set

  val hasShrunk: Boolean get() = shownPx < fromPx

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

internal class SectionClosing(var anchor: SectionCloseAnchor = SectionCloseAnchor.Unanchored) {
  private var current: SectionClose? = null

  fun start(fromPx: Int): SectionClose {
    end()
    return anchor.closing(fromPx).also { current = it }
  }

  fun show(heightPx: Int) {
    current?.show(heightPx)
  }

  fun endOnceShrunk() {
    if (current?.hasShrunk == true) end()
  }

  fun end() {
    current?.end()
    current = null
  }
}

internal val LocalSectionCloseAnchor = staticCompositionLocalOf { SectionCloseAnchor.Unanchored }
