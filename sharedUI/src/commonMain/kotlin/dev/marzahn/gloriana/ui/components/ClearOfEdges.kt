package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec

@OptIn(ExperimentalFoundationApi::class)
internal class ClearOfEdges(private val margin: Float) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val leading = offset - margin
    val trailingPastEnd = offset + size + margin - containerSize
    val largerThanClearArea = size + 2 * margin > containerSize
    return when {
      leading >= 0f && trailingPastEnd <= 0f -> 0f
      leading < 0f || largerThanClearArea -> leading
      else -> trailingPastEnd
    }
  }
}
