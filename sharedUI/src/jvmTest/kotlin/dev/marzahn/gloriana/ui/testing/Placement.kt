package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.unit.DpRect
import kotlin.test.assertTrue

fun assertStacked(vararg parts: Pair<String, DpRect>) {
  parts.toList().zipWithNext { (upperName, upper), (lowerName, lower) ->
    assertTrue(upper.bottom <= lower.top, "$upperName $upper overlaps $lowerName $lower below it")
  }
}

fun assertSideBySide(vararg parts: Pair<String, DpRect>) {
  parts.toList().zipWithNext { (firstName, first), (nextName, next) ->
    assertTrue(first.right <= next.left, "$firstName $first overlaps $nextName $next beside it")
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
