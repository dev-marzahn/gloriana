package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_settings
import org.jetbrains.compose.resources.stringResource

internal val LocalPageBack = staticCompositionLocalOf<@Composable (onBack: () -> Unit) -> PageBack> {
  { onBack -> PageBack(stringResource(Res.string.back_to_settings), onBack) }
}
