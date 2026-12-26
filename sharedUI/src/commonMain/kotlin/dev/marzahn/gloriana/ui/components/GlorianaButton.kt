package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.in_progress
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

enum class ButtonKind { Primary, Tonal, Secondary, Ghost, Inverse, Danger, DangerTonal }

enum class LabelEdge { Padded, FlushStart }

private fun Modifier.pulledInBy(start: Dp, edge: LabelEdge): Modifier = when (edge) {
  LabelEdge.Padded -> this
  LabelEdge.FlushStart -> layout { measurable, constraints ->
    val pull = start.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = pull))
    layout((placeable.width - pull).coerceAtLeast(0), placeable.height) { placeable.placeRelative(-pull, 0) }
  }
}

@Composable
private fun buttonLook(kind: ButtonKind, opaqueSurface: Boolean): ControlLook {
  val colors = GlorianaTheme.colors
  return when (kind) {
    ButtonKind.Primary -> ControlLook(colors.accent, colors.accentFg, hasContainer = true)
    ButtonKind.Tonal -> ControlLook(colors.accentContainer, colors.onAccentContainer, hasContainer = true)
    ButtonKind.Secondary -> ControlLook(
      container = if (opaqueSurface) colors.raised else Color.Transparent,
      content = colors.text,
      hasContainer = opaqueSurface,
      border = colors.borderStrong,
    )
    ButtonKind.Ghost -> ControlLook(Color.Transparent, colors.text, hasContainer = false)
    ButtonKind.Inverse -> ControlLook(colors.inverse, colors.inverseFg, hasContainer = true, onInverse = true)
    ButtonKind.Danger -> ControlLook(colors.danger, colors.onDanger, hasContainer = true)
    ButtonKind.DangerTonal -> ControlLook(colors.dangerContainer, colors.onDangerContainer, hasContainer = true)
  }
}

@Composable
fun GlorianaButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  kind: ButtonKind = ButtonKind.Secondary,
  icon: DrawableResource? = null,
  size: ButtonSize = ButtonSize.S,
  enabled: Boolean = true,
  stateDescription: String? = null,
  running: Boolean? = null,
  spokenLabel: String? = null,
  labelLines: Int = Int.MAX_VALUE,
  labelEdge: LabelEdge = LabelEdge.Padded,
  targetPadding: PaddingValues? = null,
  takesFocus: Boolean = true,
  opaqueSurface: Boolean = false,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val busy = running == true
  val scale = size.scale()
  val visuals = rememberControlVisuals(buttonLook(kind, opaqueSurface), enabled, scale.round, interactionSource)
  val spokenState = stateDescription ?: if (busy) stringResource(Res.string.in_progress) else null
  val press = Modifier
    .describingState(spokenState, live = busy)
    .pressTarget(interactionSource, enabled, takesFocus) { if (!busy) onClick() }
  val area = PressArea(press, targetPadding)
  val chipped = kind == ButtonKind.Primary && icon != null
  ControlSurface(
    interactionSource,
    visuals,
    modifier.pulledInBy(scale.insets.side, labelEdge).then(area.aroundFace),
    Modifier
      .speaking(spokenLabel)
      .heightIn(min = size.minHeight)
      .widthIn(min = scale.insets.minWidth)
      .then(area.onFace),
  ) {
    Row(
      Modifier.padding(scale.insets.padding(size.minHeight, chipEnded = chipped)),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val shownLabel = @Composable {
        Text(
          label,
          if (spokenLabel == null) Modifier else Modifier.unheard(AnnotatedString(label)),
          style = scale.labelStyle,
          maxLines = labelLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (icon == null && running == null) {
        shownLabel()
      } else {
        val shownIcon = icon?.let { drawable ->
          @Composable { ButtonIcon(drawable, if (chipped) chipModifier(scale.insets.chip, enabled) else Modifier) }
        }
        BusyContent(busy, scale.insets.iconGap, shownIcon, shownLabel)
      }
    }
  }
}

private fun Modifier.speaking(label: String?): Modifier =
  if (label == null) this else semantics { contentDescription = label }

@Composable
@ReadOnlyComposable
private fun chipModifier(size: Dp, enabled: Boolean): Modifier {
  val color = if (enabled) GlorianaTheme.colors.accentChip else Color.Transparent
  return Modifier.size(size).background(color, GlorianaTheme.shapes.pill)
}

@Composable
private fun ButtonIcon(icon: DrawableResource, modifier: Modifier = Modifier) {
  Box(modifier, contentAlignment = Alignment.Center) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonIconSize))
  }
}
