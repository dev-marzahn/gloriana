package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EditButtons(
  saving: Boolean,
  canSave: Boolean,
  onCancel: () -> Unit,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    GlorianaButton(stringResource(Res.string.cancel), onCancel, kind = ButtonKind.Ghost, enabled = !saving)
    SaveButton(saving, enabled = canSave && !saving, onSave)
  }
}
