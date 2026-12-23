package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabled

internal val RadioButtonSize = 24.dp

@Composable
fun GlorianaCheckbox(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = GlorianaTheme.colors
  ControlFrame(interactionSource, GlorianaTheme.shapes.tag, modifier) {
    Checkbox(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
      colors = CheckboxDefaults.colors(
        checkedColor = colors.accent,
        uncheckedColor = colors.textSubtle,
        checkmarkColor = colors.accentFg,
        disabledCheckedColor = colors.accent.disabled(),
        disabledUncheckedColor = colors.textSubtle.disabled(),
      ),
      interactionSource = interactionSource,
    )
  }
}

@Composable
fun GlorianaRadioButton(
  selected: Boolean,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val colors = GlorianaTheme.colors
  ControlFrame(interactionSource, GlorianaTheme.shapes.pill, modifier) {
    RadioButton(
      selected = selected,
      onClick = onClick,
      modifier = Modifier.size(RadioButtonSize),
      enabled = enabled,
      colors = RadioButtonDefaults.colors(
        selectedColor = colors.accent,
        unselectedColor = colors.textSubtle,
        disabledSelectedColor = colors.accent.disabled(),
        disabledUnselectedColor = colors.textSubtle.disabled(),
      ),
      interactionSource = interactionSource,
    )
  }
}
