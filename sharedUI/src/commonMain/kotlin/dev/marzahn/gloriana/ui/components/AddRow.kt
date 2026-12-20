package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Spacing
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val DashOn = 4.dp
private val DashOff = 3.dp
private val AddRowIconSize = ElizabethTokens.iconDefault

enum class AddRowSize(val buttonSize: ButtonSize) {
  S(ButtonSize.S),
  M(ButtonSize.M),
  ;

  companion object {
    fun forDensity(density: ListDensity): AddRowSize = if (density == ListDensity.Pane) S else M
  }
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
  size: AddRowSize,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: DrawableResource = Res.drawable.ic_add,
  spokenLabel: String? = null,
) {
  val metrics = AddRowMetrics(GlorianaTheme.spacing)
  val colors = GlorianaTheme.colors
  val shapes = GlorianaTheme.shapes
  val disabled = disabledControlColors(hasContainer = false, hasBorder = true)
  val content by animateLookColor(if (enabled) colors.text else disabled.content)
  val outline by animateLookColor(if (enabled) colors.borderStrong else disabled.border)
  val shape = if (size == AddRowSize.M) shapes.panel else shapes.control
  val radius = if (size == AddRowSize.M) shapes.panelRadius else shapes.controlRadius
  val interactionSource = remember { MutableInteractionSource() }
  val spoken = if (spokenLabel == null) Modifier else Modifier.semantics { contentDescription = spokenLabel }
  ControlFrame(interactionSource, shape, modifier.fillMaxWidth(), Feedback.Standard, content) {
    Row(
      Modifier
        .fillMaxWidth()
        .clickable(interactionSource, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .then(spoken)
        .dashedOutline(outline, radius)
        .heightIn(min = size.buttonSize.minHeight)
        .padding(horizontal = metrics.padding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(metrics.gap),
    ) {
      Icon(painterResource(icon), null, Modifier.size(AddRowIconSize), tint = content)
      Text(
        label,
        if (spokenLabel == null) Modifier else Modifier.clearAndSetSemantics {},
        style = GlorianaTheme.type.material.labelLarge,
        color = content,
      )
    }
  }
}

private fun Modifier.dashedOutline(outline: Color, radius: Dp): Modifier = drawBehind {
  val stroke = ElizabethTokens.hairline.toPx()
  drawRoundRect(
    color = outline,
    topLeft = Offset(stroke / 2, stroke / 2),
    size = Size(size.width - stroke, size.height - stroke),
    cornerRadius = CornerRadius(radius.toPx()),
    style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(DashOn.toPx(), DashOff.toPx()))),
  )
}
