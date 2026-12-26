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
import dev.marzahn.gloriana.ui.resources.bulk_count_files_failed
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_drive_folder_upload
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.ic_smart_button_20
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.import_not_while_another_runs
import dev.marzahn.gloriana.ui.resources.import_row_running
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_count
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_none
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_row
import dev.marzahn.gloriana.ui.resources.sillytavern_import_row
import dev.marzahn.gloriana.ui.resources.sillytavern_import_row_last
import dev.marzahn.gloriana.ui.resources.sillytavern_import_row_last_failed
import dev.marzahn.gloriana.ui.resources.sillytavern_import_row_reading
import dev.marzahn.gloriana.ui.resources.sillytavern_import_row_short
import dev.marzahn.gloriana.ui.resources.sillytavern_import_title
import dev.marzahn.gloriana.ui.resources.tavo_import_row
import dev.marzahn.gloriana.ui.resources.tavo_import_row_last
import dev.marzahn.gloriana.ui.resources.tavo_import_row_last_failed
import dev.marzahn.gloriana.ui.resources.tavo_import_row_reading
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

internal class ExplanationCopy(private val full: StringResource, private val inPane: StringResource) {
  @Composable
  fun line(density: ListDensity): RowLine =
    RowLine.Explanation(stringResource(if (density == ListDensity.Pane) inPane else full))
}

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

private class ImportRowCopy(
  val title: StringResource,
  val icon: DrawableResource,
  val idle: ExplanationCopy,
  val reading: StringResource,
  val finishedFailed: StringResource,
  val finished: @Composable (ImportRowState.Finished) -> String,
)

private val TavoImportCopy = ImportRowCopy(
  title = Res.string.tavo_import_title,
  icon = Res.drawable.ic_move_to_inbox_20,
  idle = ExplanationCopy(full = Res.string.tavo_import_row, inPane = Res.string.tavo_import_row_short),
  reading = Res.string.tavo_import_row_reading,
  finishedFailed = Res.string.tavo_import_row_last_failed,
  finished = { stringResource(Res.string.tavo_import_row_last, it.imported, it.skipped, it.failed) },
)

private val SillyTavernImportCopy = ImportRowCopy(
  title = Res.string.sillytavern_import_title,
  icon = Res.drawable.ic_drive_folder_upload,
  idle = ExplanationCopy(full = Res.string.sillytavern_import_row, inPane = Res.string.sillytavern_import_row_short),
  reading = Res.string.sillytavern_import_row_reading,
  finishedFailed = Res.string.sillytavern_import_row_last_failed,
  finished = {
    stringResource(
      Res.string.sillytavern_import_row_last,
      pluralStringResource(Res.plurals.import_count_imported, it.imported, it.imported),
      pluralStringResource(Res.plurals.import_count_skipped, it.skipped, it.skipped),
      pluralStringResource(Res.plurals.bulk_count_files_failed, it.failed, it.failed),
    )
  },
)

@Composable
private fun ImportSettingsRow(
  copy: ImportRowCopy,
  status: ImportRowState,
  selected: Boolean,
  density: ListDensity,
  onPick: () -> Unit,
  onOpen: () -> Unit,
) {
  val enabled = status !is ImportRowState.Disabled
  val line = when (status) {
    ImportRowState.Idle,
    ImportRowState.Disabled,
    -> copy.idle.line(density)
    ImportRowState.Reading -> RowLine.Running(stringResource(copy.reading))
    is ImportRowState.Running ->
      RowLine.Running(stringResource(Res.string.import_row_running, status.done, status.of))
    is ImportRowState.Finished -> RowLine.Plain(copy.finished(status))
    ImportRowState.FinishedFailed -> RowLine.Plain(stringResource(copy.finishedFailed))
  }
  val onClick = when (status) {
    ImportRowState.Idle -> onPick
    ImportRowState.Disabled -> null
    ImportRowState.Reading,
    is ImportRowState.Running,
    is ImportRowState.Finished,
    ImportRowState.FinishedFailed,
    -> onOpen
  }
  val thirdLine = if (!enabled) {
    RowLine.Plain(stringResource(Res.string.import_not_while_another_runs), LineTone.Subtle)
  } else {
    null
  }
  ListRow(
    name = stringResource(copy.title),
    line = line,
    onClick = onClick,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    thirdLine = thirdLine,
    trailing = { SettingsTrailingIcon(SettingsRowEnd.Page, enabled = enabled) },
    avatar = { RowTile(copy.icon, density, enabled = enabled) },
    enabled = enabled,
  )
}

@Composable
internal fun TavoImportRow(
  status: ImportRowState,
  selected: Boolean,
  density: ListDensity,
  onPick: () -> Unit,
  onOpen: () -> Unit,
) = ImportSettingsRow(TavoImportCopy, status, selected, density, onPick, onOpen)

@Composable
internal fun SillyTavernImportRow(
  status: ImportRowState,
  selected: Boolean,
  density: ListDensity,
  onPick: () -> Unit,
  onOpen: () -> Unit,
) = ImportSettingsRow(SillyTavernImportCopy, status, selected, density, onPick, onOpen)
