package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.InteractionState
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.interactionState
import dev.marzahn.gloriana.ui.theme.pick

private fun LookColors.uncheckedTrack(state: InteractionState): Color = when (state) {
  InteractionState.Rest -> surface2
  InteractionState.Hovered -> surface3
  InteractionState.Pressed -> border
}

private fun LookColors.checkedTrack(state: InteractionState): Color = state.pick(accent, accentHover)

@Composable
fun GlorianaSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  label: String? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val state = interactionSource.interactionState()
  val colors = GlorianaTheme.colors
  val checkedTrack by animateLookColor(colors.checkedTrack(state))
  val uncheckedTrack by animateLookColor(colors.uncheckedTrack(state))
  ControlFrame(interactionSource, GlorianaTheme.shapes.pill, modifier) {
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (label == null) Modifier else Modifier.semantics { contentDescription = label },
      enabled = enabled,
      colors = SwitchDefaults.colors(
        checkedThumbColor = colors.accentFg,
        checkedTrackColor = checkedTrack,
        checkedBorderColor = Color.Transparent,
        checkedIconColor = colors.accent,
        uncheckedThumbColor = colors.textSubtle,
        uncheckedTrackColor = uncheckedTrack,
        uncheckedBorderColor = colors.textSubtle,
        uncheckedIconColor = colors.surface2,
        disabledCheckedThumbColor = colors.accentFg.disabled(),
        disabledCheckedTrackColor = colors.accent.disabled(),
        disabledCheckedBorderColor = Color.Transparent,
        disabledCheckedIconColor = colors.accent.disabled(),
        disabledUncheckedThumbColor = colors.textSubtle.disabled(),
        disabledUncheckedTrackColor = colors.surface2.disabled(),
        disabledUncheckedBorderColor = colors.textSubtle.disabled(),
        disabledUncheckedIconColor = colors.surface2.disabled(),
      ),
      interactionSource = interactionSource,
    )
  }
}
