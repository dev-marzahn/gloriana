package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth

enum class Edge { Start, End }

@Immutable
data class EdgeAlignment(val edge: Edge, val inset: Dp)

@Composable
internal fun Modifier.inkOnInset(painter: Painter, inset: Dp, edge: Edge): Modifier {
  val inkWidth = with(LocalDensity.current) { painter.intrinsicSize.width.toDp() }
  return centredFromEdge(inset + inkWidth / 2, edge)
}

private fun Modifier.centredFromEdge(centre: Dp, edge: Edge): Modifier = layout { measurable, constraints ->
  val centrePx = centre.roundToPx()
  val symmetricWidth = minOf(constraints.maxWidth, 2 * centrePx)
  val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = symmetricWidth))
  val fromEdge = centrePx - placeable.width / 2
  val width = constraints.constrainWidth(fromEdge + placeable.width)
  layout(width, placeable.height) {
    val x = when (edge) {
      Edge.Start -> fromEdge
      Edge.End -> width - placeable.width - fromEdge
    }
    placeable.placeRelative(x, 0)
  }
}
