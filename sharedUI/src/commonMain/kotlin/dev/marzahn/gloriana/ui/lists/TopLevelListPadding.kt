package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

val topLevelListInset: Dp
  @Composable @ReadOnlyComposable get() = GlorianaTheme.spacing.s8

@Composable
@ReadOnlyComposable
fun topLevelListPadding(inPane: Boolean): PaddingValues {
  val inset = topLevelListInset
  return PaddingValues(inset, if (inPane) inset else 0.dp, inset, GlorianaTheme.spacing.s16)
}

@Composable
@ReadOnlyComposable
fun listContentGutter(inPane: Boolean): Dp = if (inPane) topLevelListInset else GlorianaTheme.gutter

@Composable
@ReadOnlyComposable
fun drawnBoxInset(density: ListDensity): Dp = listContentGutter(density == ListDensity.Pane) - topLevelListInset
