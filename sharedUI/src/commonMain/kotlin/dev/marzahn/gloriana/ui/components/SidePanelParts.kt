package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

internal val SidePanelValueRowMinHeight = 64.dp

@Composable
@ReadOnlyComposable
internal fun Modifier.sidePanelRowText(): Modifier = padding(vertical = GlorianaTheme.spacing.s10)

@Composable
internal fun SidePanelLine(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    modifier.padding(horizontal = GlorianaTheme.spacing.s16),
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
internal fun SidePanelNoteUnderPanel(text: String) {
  SidePanelLine(text, Modifier.padding(top = GlorianaTheme.spacing.s8))
}
