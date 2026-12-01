package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_smart_button_20
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_count
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_none
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_row
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val ChevronSize = 24.dp

@Composable
internal fun explanationFor(density: ListDensity, full: StringResource, inPane: StringResource): RowLine =
  RowLine.Explanation(stringResource(if (density == ListDensity.Pane) inPane else full))

@Composable
internal fun DestinationRow(
  name: String,
  line: RowLine?,
  icon: DrawableResource,
  selected: Boolean,
  density: ListDensity,
  thirdLine: RowLine? = null,
  onClick: () -> Unit,
) {
  ListRow(
    name = name,
    line = line,
    onClick = onClick,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    thirdLine = thirdLine,
    trailing = if (density == ListDensity.Pane) {
      null
    } else {
      {
        Icon(
          painterResource(Res.drawable.ic_chevron_right),
          null,
          Modifier.size(ChevronSize),
          tint = GlorianaTheme.colors.textMuted,
        )
      }
    },
    avatar = { RowTile(icon, density) },
  )
}

@Composable
internal fun ShortcutButtonsRow(count: Int?, selected: Boolean, density: ListDensity, onOpen: () -> Unit) =
  DestinationRow(
    stringResource(Res.string.shortcut_buttons),
    count?.let { RowLine.Plain(shortcutCount(it)) },
    Res.drawable.ic_smart_button_20,
    selected,
    density,
    thirdLine = RowLine.Explanation(stringResource(Res.string.shortcut_buttons_row))
      .takeUnless { density == ListDensity.Pane },
    onClick = onOpen,
  )

@Composable
private fun shortcutCount(count: Int): String = if (count == 0) {
  stringResource(Res.string.shortcut_buttons_none)
} else {
  pluralStringResource(Res.plurals.shortcut_buttons_count, count, count)
}
