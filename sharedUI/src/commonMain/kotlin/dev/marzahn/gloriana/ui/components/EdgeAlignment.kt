package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth

enum class Edge { Start, End }

@Immutable
data class EdgeAlignment(val edge: Edge, val inset: Dp)

internal fun Modifier.inkOnEdge(inkWidth: Dp, alignment: EdgeAlignment?): Modifier =
  if (alignment == null) this else centredFromEdge(alignment.inset + inkWidth / 2, alignment.edge)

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
