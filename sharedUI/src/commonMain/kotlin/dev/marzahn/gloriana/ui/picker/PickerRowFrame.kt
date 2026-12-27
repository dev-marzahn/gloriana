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
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.components.aboveOthersWhileFocused
import dev.marzahn.gloriana.ui.components.rowLook
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource

internal val PickerRowMinHeight = 64.dp

@Composable
internal fun PickerRowFrame(
  current: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  minHeight: Dp = PickerRowMinHeight,
  verticalPadding: Dp = GlorianaTheme.spacing.s10,
  enabled: Boolean = true,
  trailing: @Composable () -> Unit = { if (current) Icon(painterResource(Res.drawable.ic_check_20), null) },
  content: @Composable RowScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val look = rowLook(selected = current, liveChanges = 0)
  CompositionLocalProvider(LocalContentColor provides look.name) {
    Row(
      modifier
        .aboveOthersWhileFocused()
        .fillMaxWidth()
        .tappable(shape, enabled = enabled, onClick = onClick)
        .semantics { selected = current }
        .background(look.fill, shape)
        .border(ElizabethTokens.hairline, look.edge, shape)
        .heightIn(min = minHeight)
        .padding(horizontal = spacing.s8, vertical = verticalPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      content()
      trailing()
    }
  }
}
