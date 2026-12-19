package dev.marzahn.gloriana.ui.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun PickerRowFrame(
  current: Boolean,
  minHeight: Dp,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  verticalPadding: Dp = GlorianaTheme.spacing.s10,
  content: @Composable RowScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Row(
    modifier
      .fillMaxWidth()
      .tappable(shape, onClick = onClick)
      .semantics { selected = current }
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = minHeight)
      .padding(horizontal = spacing.s8, vertical = verticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    content()
    if (current) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
  }
}
