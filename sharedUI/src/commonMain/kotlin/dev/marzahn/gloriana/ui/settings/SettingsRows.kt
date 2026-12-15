package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.ic_smart_button_20
import dev.marzahn.gloriana.ui.resources.import_not_while_another_runs
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_count
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_none
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_row
import dev.marzahn.gloriana.ui.resources.tavo_import_row
import dev.marzahn.gloriana.ui.resources.tavo_import_row_last
import dev.marzahn.gloriana.ui.resources.tavo_import_row_last_failed
import dev.marzahn.gloriana.ui.resources.tavo_import_row_reading
import dev.marzahn.gloriana.ui.resources.tavo_import_row_running
import dev.marzahn.gloriana.ui.resources.tavo_import_row_short
import dev.marzahn.gloriana.ui.resources.tavo_import_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val TrailingIconSize = 24.dp

internal const val SETTINGS_CHEVRON_TAG = "settings-trailing-chevron"
internal const val SETTINGS_DROPDOWN_TAG = "settings-trailing-dropdown"

internal enum class SettingsRowEnd(val icon: DrawableResource, val tag: String) {
  Page(Res.drawable.ic_chevron_right, SETTINGS_CHEVRON_TAG),
  Choice(Res.drawable.ic_arrow_drop_down, SETTINGS_DROPDOWN_TAG),
}

@Composable
internal fun SettingsTrailingIcon(end: SettingsRowEnd, enabled: Boolean = true) {
  Icon(
    painterResource(end.icon),
    contentDescription = null,
    modifier = Modifier.size(TrailingIconSize).testTag(end.tag),
    tint = GlorianaTheme.colors.textSubtle.disabledUnless(enabled),
  )
}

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
      { SettingsTrailingIcon(SettingsRowEnd.Page) }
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

@Composable
internal fun TavoImportRow(
  status: TavoImportRowState,
  selected: Boolean,
  density: ListDensity,
  onPick: () -> Unit,
  onOpen: () -> Unit,
) {
  val enabled = status !is TavoImportRowState.Disabled
  val line = when (status) {
    TavoImportRowState.Idle,
    TavoImportRowState.Disabled,
    -> explanationFor(density, Res.string.tavo_import_row, Res.string.tavo_import_row_short)
    TavoImportRowState.Reading -> RowLine.Running(stringResource(Res.string.tavo_import_row_reading))
    is TavoImportRowState.Running ->
      RowLine.Running(stringResource(Res.string.tavo_import_row_running, status.done, status.of))
    is TavoImportRowState.Finished -> RowLine.Plain(
      stringResource(Res.string.tavo_import_row_last, status.imported, status.skipped, status.failed),
    )
    TavoImportRowState.FinishedFailed ->
      RowLine.Plain(stringResource(Res.string.tavo_import_row_last_failed))
  }
  val onClick = when (status) {
    TavoImportRowState.Idle -> onPick
    TavoImportRowState.Disabled -> null
    TavoImportRowState.Reading,
    is TavoImportRowState.Running,
    is TavoImportRowState.Finished,
    TavoImportRowState.FinishedFailed,
    -> onOpen
  }
  val thirdLine = if (!enabled) {
    RowLine.Plain(stringResource(Res.string.import_not_while_another_runs), LineTone.Subtle)
  } else {
    null
  }
  ListRow(
    name = stringResource(Res.string.tavo_import_title),
    line = line,
    onClick = onClick,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    thirdLine = thirdLine,
    trailing = { SettingsTrailingIcon(SettingsRowEnd.Page, enabled = enabled) },
    avatar = { RowTile(Res.drawable.ic_move_to_inbox_20, density, enabled = enabled) },
    enabled = enabled,
  )
}
