package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.marzahn.elizabeth.ElizabethTokens

private val GapReach = ElizabethTokens.space8

internal fun Modifier.reachingVertically(above: Dp, below: Dp = 0.dp): Modifier = layout { measurable, constraints ->
  val abovePx = above.roundToPx()
  val reachPx = abovePx + below.roundToPx()
  val placeable = measurable.measure(constraints.offset(vertical = reachPx))
  layout(placeable.width, (placeable.height - reachPx).coerceAtLeast(0)) { placeable.place(0, -abovePx) }
}

private class TouchTargetsIntoGaps(platform: ViewConfiguration) : ViewConfiguration by platform {
  private val targetWidth = platform.minimumTouchTargetSize.width
  var contentHeight = 0.dp

  override val minimumTouchTargetSize: DpSize get() = DpSize(targetWidth, contentHeight + GapReach * 2)
}

@Composable
internal fun TouchesReachIntoGaps(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val density = LocalDensity.current
  val platform = LocalViewConfiguration.current
  val targets = remember(platform) { TouchTargetsIntoGaps(platform) }
  Box(
    modifier
      .reachingVertically(above = GapReach, below = GapReach)
      .pointerInput(Unit) { }
      .padding(vertical = GapReach)
      .onSizeChanged { targets.contentHeight = with(density) { it.height.toDp() } },
  ) {
    CompositionLocalProvider(LocalViewConfiguration provides targets, content)
  }
}
