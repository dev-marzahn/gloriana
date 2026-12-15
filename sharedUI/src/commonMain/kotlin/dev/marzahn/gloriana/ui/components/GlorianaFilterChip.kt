package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabled
import dev.marzahn.gloriana.ui.theme.focusRing
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val ChipHeightCompact = 32.dp
private val ChipHeightExpanded = 28.dp
private val ChipIconSize = 18.dp
private val ChipBorderWidth = 1.dp

@Composable
fun GlorianaFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  leadingIcon: DrawableResource,
  modifier: Modifier = Modifier,
  trailingIcon: DrawableResource? = null,
  enabled: Boolean = true,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val dense = GlorianaTheme.widthClass.pointerDense
  val height = if (dense) ChipHeightExpanded else ChipHeightCompact
  val interactionSource = remember { MutableInteractionSource() }
  val borderColor = if (selected) colors.accent else colors.borderStrong
  FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, style = GlorianaTheme.type.material.labelLarge, maxLines = 1) },
    modifier = modifier.height(height).focusRing(interactionSource, shape),
    enabled = enabled,
    leadingIcon = { Icon(painterResource(leadingIcon), null, Modifier.size(ChipIconSize)) },
    trailingIcon = trailingIcon?.let { icon ->
      { Icon(painterResource(icon), null, Modifier.size(ChipIconSize)) }
    },
    shape = shape,
    colors = FilterChipDefaults.filterChipColors(
      containerColor = colors.raised,
      labelColor = colors.textMuted,
      iconColor = colors.textMuted,
      selectedContainerColor = colors.accentSoft,
      selectedLabelColor = colors.accentText,
      selectedLeadingIconColor = colors.accentText,
      selectedTrailingIconColor = colors.accentText,
      disabledContainerColor = colors.raised.disabled(),
      disabledLabelColor = colors.textMuted.disabled(),
      disabledLeadingIconColor = colors.textMuted.disabled(),
      disabledTrailingIconColor = colors.textMuted.disabled(),
      disabledSelectedContainerColor = colors.accentSoft.disabled(),
    ),
    border = BorderStroke(ChipBorderWidth, if (enabled) borderColor else borderColor.disabled()),
    interactionSource = interactionSource,
  )
}
