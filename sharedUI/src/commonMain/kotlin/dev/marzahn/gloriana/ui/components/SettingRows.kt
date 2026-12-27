package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource

private val InfoIconSize = 16.dp
private val NarrowestText = 120.dp

@Composable
fun SettingRow(
  title: String,
  hint: AnnotatedString?,
  error: String?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  control: @Composable () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val policy = remember(spacing) { SettingRowPolicy(gapBeside = spacing.s16, gapUnder = spacing.s8) }
  Layout(
    content = {
      SettingLabel(title, hint, error = error, enabled = enabled)
      Box { control() }
    },
    modifier = modifier.fillMaxWidth().keptInViewWhileTypedIn(),
    measurePolicy = policy,
  )
}

private class SettingRowPolicy(private val gapBeside: Dp, private val gapUnder: Dp) : MeasurePolicy {
  override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
    val (label, control) = measurables
    val width = constraints.maxWidth
    val room = constraints.copy(minWidth = 0, minHeight = 0)
    val controlPlaced = control.measure(room)
    val besideWidth = width - controlPlaced.width - gapBeside.roundToPx()
    if (besideWidth < (NarrowestText * fontScale).roundToPx()) {
      val labelPlaced = label.measure(room)
      val controlTop = labelPlaced.height + gapUnder.roundToPx()
      return layout(width, controlTop + controlPlaced.height) {
        labelPlaced.placeRelative(0, 0)
        controlPlaced.placeRelative(0, controlTop)
      }
    }
    val labelPlaced = label.measure(room.copy(maxWidth = besideWidth))
    val height = maxOf(labelPlaced.height, controlPlaced.height)
    return layout(width, height) {
      labelPlaced.placeRelative(0, (height - labelPlaced.height) / 2)
      controlPlaced.placeRelative(width - controlPlaced.width, (height - controlPlaced.height) / 2)
    }
  }
}

@Composable
internal fun SwitchRow(
  title: String,
  hint: AnnotatedString,
  checked: Boolean,
  enabled: Boolean,
  onChange: (Boolean) -> Unit,
) {
  PanelSwitch(checked, enabled, onChange, Modifier.padsItselfInPanel()) { switch ->
    SettingRow(title, hint, error = null, Modifier.panelRowPadding(), enabled, switch)
  }
}

@Composable
internal fun PanelSwitch(
  checked: Boolean,
  enabled: Boolean,
  onChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  row: @Composable (switch: @Composable () -> Unit) -> Unit,
) {
  val states = GlorianaIndication(GlorianaTheme.shapes.panelRow)
  ToggleableRow(checked, Role.Switch, onChange, modifier, enabled, states) { source ->
    row {
      CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        GlorianaSwitch(checked, null, enabled = enabled, interactionSource = source, drawsStates = false)
      }
    }
  }
}

@Composable
fun SettingLabel(
  title: String,
  hint: AnnotatedString?,
  modifier: Modifier = Modifier,
  error: String? = null,
  enabled: Boolean = true,
) {
  Column(modifier.fadeWhenDisabled(enabled), verticalArrangement = Arrangement.spacedBy(ElizabethTokens.space2)) {
    Text(title, style = GlorianaTheme.type.material.bodyLarge, color = GlorianaTheme.colors.text)
    FieldNote(hint, error)
  }
}

@Composable
fun InfoLine(text: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(
    modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    Icon(painterResource(Res.drawable.ic_info_20), null, Modifier.size(InfoIconSize), tint = colors.textSubtle)
    Text(text, style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
  }
}
