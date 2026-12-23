package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp

val PlatformMinimumTouchTarget = 48.dp

fun SemanticsNodeInteraction.touchBounds(): DpRect {
  val node = fetchSemanticsNode()
  val touch = node.touchBoundsInRoot
  return with(node.layoutInfo.density) {
    DpRect(touch.left.toDp(), touch.top.toDp(), touch.right.toDp(), touch.bottom.toDp())
  }
}
