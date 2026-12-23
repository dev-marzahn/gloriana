package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.TextLayoutResult

@Stable
class TextPlacement {
  private var coordinates: LayoutCoordinates? = null
  internal var layout: () -> TextLayoutResult? by mutableStateOf({ null })

  internal val modifier: Modifier = Modifier.onPlaced { coordinates = it }

  internal fun caretIn(container: LayoutCoordinates, offset: Int): Rect? {
    val text = coordinates?.takeIf { it.isAttached }
    val laidOut = layout()
    if (text == null || laidOut == null) return null
    val caret = laidOut.getCursorRect(offset.coerceIn(0, laidOut.layoutInput.text.length))
    return Rect(container.localPositionOf(text, caret.topLeft), caret.size)
  }
}
