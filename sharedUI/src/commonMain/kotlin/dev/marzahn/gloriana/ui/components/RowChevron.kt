package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun RowChevron(modifier: Modifier = Modifier) {
  Icon(
    painterResource(Res.drawable.ic_chevron_right_20),
    null,
    modifier.size(ElizabethTokens.iconSmall),
    tint = GlorianaTheme.colors.textMuted,
  )
}
