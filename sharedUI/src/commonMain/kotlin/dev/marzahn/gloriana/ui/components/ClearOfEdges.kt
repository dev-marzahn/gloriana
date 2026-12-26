package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.theme.FocusRingExtent

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ScrollsFocusClearOfEdges(margin: Dp = FocusRingExtent, scroller: @Composable () -> Unit) {
  val marginPx = with(LocalDensity.current) { margin.toPx() }
  val clearOfEdges = remember(marginPx) { ClearOfEdges(marginPx) }
  CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfEdges, content = scroller)
}

@OptIn(ExperimentalFoundationApi::class)
private class ClearOfEdges(private val margin: Float) : BringIntoViewSpec {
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
