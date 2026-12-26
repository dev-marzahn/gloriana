package dev.marzahn.gloriana.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@Composable
internal fun MutedLine(text: String) {
  Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
}
