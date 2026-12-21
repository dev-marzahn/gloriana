package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.search_clear
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PickerNoMatch(message: String, onClearQuery: () -> Unit, modifier: Modifier = Modifier) {
  Column(
    modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Text(
      message,
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    GlorianaButton(label = stringResource(Res.string.search_clear), onClick = onClearQuery, kind = ButtonKind.Ghost)
  }
}
