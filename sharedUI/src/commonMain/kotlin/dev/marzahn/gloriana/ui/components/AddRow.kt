package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Spacing
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val DashOn = 4.dp
private val DashOff = 3.dp
private val AddRowIconSize = 24.dp

private val ListDensity.addRowHeight: Dp
  get() = when (this) {
    ListDensity.Screen -> 48.dp
    ListDensity.Pane -> 40.dp
  }

private class AddRowMetrics(spacing: Spacing) {
  val padding = spacing.s12
  val gap = spacing.s10
  val horizontalChrome = padding * 2 + AddRowIconSize + gap
}

internal fun addRowWidth(labelWidth: Dp, spacing: Spacing): Dp = labelWidth + AddRowMetrics(spacing).horizontalChrome

@Composable
fun AddRow(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  density: ListDensity = ListDensity.Screen,
  enabled: Boolean = true,
  icon: DrawableResource = Res.drawable.ic_add,
) {
  val metrics = AddRowMetrics(GlorianaTheme.spacing)
  val content = GlorianaTheme.colors.textMuted.disabledUnless(enabled)
  Row(
    modifier
      .fillMaxWidth()
      .dashedAddOutline(enabled, onClick)
      .heightIn(min = density.addRowHeight)
      .padding(metrics.padding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(metrics.gap),
  ) {
    Icon(painterResource(icon), null, Modifier.size(AddRowIconSize), tint = content)
    Text(label, style = GlorianaTheme.type.material.labelLarge, color = content)
  }
}

@Composable
fun AddButton(
  label: String,
  spokenLabel: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val metrics = AddRowMetrics(GlorianaTheme.spacing)
  val content = GlorianaTheme.colors.textMuted.disabledUnless(enabled)
  Row(
    modifier
      .dashedAddOutline(enabled, onClick)
      .semantics { contentDescription = spokenLabel }
      .heightIn(min = ListDensity.Pane.addRowHeight)
      .padding(horizontal = metrics.padding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(metrics.gap),
  ) {
    Text(
      label,
      Modifier.clearAndSetSemantics {},
      style = GlorianaTheme.type.material.labelLarge,
      color = content,
    )
    Icon(painterResource(Res.drawable.ic_add), null, Modifier.size(AddRowIconSize), tint = content)
  }
}

@Composable
private fun Modifier.dashedAddOutline(enabled: Boolean, onClick: () -> Unit): Modifier {
  val outline = GlorianaTheme.colors.borderStrong.disabledUnless(enabled)
  val radius = GlorianaTheme.shapes.controlRadius
  return tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick).drawBehind {
    val stroke = 1.dp.toPx()
    drawRoundRect(
      color = outline,
      topLeft = Offset(stroke / 2, stroke / 2),
      size = Size(size.width - stroke, size.height - stroke),
      cornerRadius = CornerRadius(radius.toPx()),
      style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(DashOn.toPx(), DashOff.toPx()))),
    )
  }
}
