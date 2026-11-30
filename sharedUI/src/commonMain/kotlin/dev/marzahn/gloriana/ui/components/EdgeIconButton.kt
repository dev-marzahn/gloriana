package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_close_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_open_tight
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

enum class EdgeIcon(val inkTight: DrawableResource) {
  Back(Res.drawable.ic_arrow_back_tight),
  PanelOpen(Res.drawable.ic_right_panel_open_tight),
  PanelClose(Res.drawable.ic_right_panel_close_tight),
}

enum class Edge { Start, End }

@Composable
fun EdgeIconButton(
  icon: EdgeIcon,
  contentDescription: String,
  onClick: () -> Unit,
  edge: Edge,
  inset: Dp,
  modifier: Modifier = Modifier,
) {
  val painter = painterResource(icon.inkTight)
  GlorianaIconButton(painter, contentDescription, onClick, modifier.inkOnInset(painter, inset, edge))
}

@Composable
fun EdgeIconToggle(
  icon: EdgeIcon,
  contentDescription: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  edge: Edge,
  inset: Dp,
  modifier: Modifier = Modifier,
) {
  val painter = painterResource(icon.inkTight)
  GlorianaIconToggle(painter, contentDescription, checked, onCheckedChange, modifier.inkOnInset(painter, inset, edge))
}

@Composable
private fun Modifier.inkOnInset(painter: Painter, inset: Dp, edge: Edge): Modifier {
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
