package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
fun IconButtonRow(
  modifier: Modifier = Modifier,
  minHeight: Dp = 0.dp,
  spacing: Dp = GlorianaTheme.spacing.s8,
  content: @Composable RowScope.() -> Unit,
) {
  Row(
    modifier.heightIn(min = GlorianaTheme.widthClass.targetBox(minHeight)),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing),
  ) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
      content()
    }
  }
}
