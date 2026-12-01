package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.lorebooks_not_loaded
import dev.marzahn.gloriana.ui.resources.lorebooks_not_loaded_detail
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LorebooksNotLoadedNote(onRetry: () -> Unit) {
  RetryNote(stringResource(Res.string.lorebooks_not_loaded), Res.string.lorebooks_not_loaded_detail, onRetry = onRetry)
}
