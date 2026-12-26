package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.unit.DpRect
import kotlin.test.assertTrue

fun assertStacked(vararg parts: Pair<String, DpRect>) {
  parts.toList().zipWithNext().forEach { (upper, lower) ->
    assertTrue(upper.second.bottom <= lower.second.top, "$lower should sit below $upper")
  }
}

fun assertSideBySide(vararg parts: Pair<String, DpRect>) {
  parts.toList().zipWithNext().forEach { (first, next) ->
    assertTrue(first.second.right <= next.second.left, "$next should sit right of $first")
  }
}

fun assertInside(container: DpRect, content: DpRect, what: String) {
  val fits = content.left >= container.left && content.top >= container.top &&
    content.right <= container.right && content.bottom <= container.bottom
  assertTrue(fits, "$what $content reaches out of $container")
}

fun assertEvenGutters(container: DpRect, content: DpRect, what: String) {
  val start = content.left - container.left
  assertTrue(start.value > 0f, "$what $content touches the edge of $container")
  assertOn(start, container.right - content.right, "$what end gutter")
}
