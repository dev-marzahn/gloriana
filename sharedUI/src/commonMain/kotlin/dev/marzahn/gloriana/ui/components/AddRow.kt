package dev.marzahn.gloriana.ui.components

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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.theme.GlorianaIndication.Feedback
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledControlColors
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val DashOn = 4.dp
private val DashOff = 3.dp

enum class AddRowSize(val buttonSize: ButtonSize, val plus: DrawableResource) {
  S(ButtonSize.S, Res.drawable.ic_add_20),
  M(ButtonSize.M, Res.drawable.ic_add),
  ;

  companion object {
    fun forDensity(density: ListDensity): AddRowSize = if (density == ListDensity.Pane) S else M
  }
}

private class AddRowScale(
  val padding: Dp,
  val gap: Dp,
  val icon: Dp,
  val labelStyle: TextStyle,
  val shape: Shape,
  val radius: Dp,
)

@Composable
private fun AddRowSize.scale(): AddRowScale {
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val type = GlorianaTheme.type.material
  return when (this) {
    AddRowSize.S -> AddRowScale(
      padding = spacing.s16,
      gap = spacing.s8,
      icon = ElizabethTokens.iconSmall,
      labelStyle = type.labelLarge,
      shape = shapes.control,
      radius = shapes.controlRadius,
    )
    AddRowSize.M -> AddRowScale(
      padding = spacing.s24,
      gap = spacing.s12,
      icon = ElizabethTokens.iconDefault,
      labelStyle = type.titleMedium,
      shape = shapes.panel,
      radius = shapes.panelRadius,
    )
  }
}

@Composable
internal fun addRowWidth(label: String, size: AddRowSize): Dp {
  val scale = size.scale()
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val labelWidth = remember(measurer, label, scale.labelStyle, density) {
    with(density) { measurer.measure(label, scale.labelStyle, softWrap = false).size.width.toDp() }
  }
  return scale.padding * 2 + scale.icon + scale.gap + labelWidth
}

@Composable
fun AddRow(
  label: String,
  onClick: () -> Unit,
  size: AddRowSize,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: DrawableResource = size.plus,
  spokenLabel: String? = null,
) {
  val scale = size.scale()
  val colors = GlorianaTheme.colors
  val disabled = disabledControlColors(hasContainer = false, hasBorder = true)
  val content by animateLookColor(if (enabled) colors.text else disabled.content)
  val outline by animateLookColor(if (enabled) colors.borderStrong else disabled.border)
  val interactionSource = remember { MutableInteractionSource() }
  val spoken = if (spokenLabel == null) Modifier else Modifier.semantics { contentDescription = spokenLabel }
  ControlFrame(interactionSource, scale.shape, modifier.fillMaxWidth(), Feedback.Standard, content) {
    Row(
      Modifier
        .fillMaxWidth()
        .pressTarget(interactionSource, enabled, takesFocus = true, onClick)
        .then(spoken)
        .dashedOutline(outline, scale.radius)
        .heightIn(min = size.buttonSize.minHeight)
        .padding(horizontal = scale.padding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(scale.gap),
    ) {
      Icon(painterResource(icon), null, Modifier.size(scale.icon), tint = content)
      Text(
        label,
        if (spokenLabel == null) Modifier else Modifier.clearAndSetSemantics {},
        style = scale.labelStyle,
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
