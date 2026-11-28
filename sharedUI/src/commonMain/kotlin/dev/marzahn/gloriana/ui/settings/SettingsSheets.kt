package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.DeleteConnectionQuestion
import dev.marzahn.gloriana.ui.connections.StartOverConfirmation
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet

@Composable
internal fun SettingsSheets(state: SettingsState, selected: NavKey?, onIntent: (SettingsIntent) -> Unit) {
  state.rowsAtWork.withoutPage(selected).forEach { (row, work) ->
    DeleteConnectionQuestion(
      row.connection,
      row.isDefault,
      work,
      onConfirm = { onIntent(SettingsIntent.ConfirmDelete(row)) },
      onDismiss = { onIntent(SettingsIntent.CancelDelete(row)) },
    )
  }
  state.unlock?.let { prompt -> UnlockPromptSheet(prompt) { onIntent(SettingsIntent.Passphrase(it)) } }
  state.startOver?.let { sheet ->
    StartOverConfirmation(
      connections = sheet.holding,
      erasing = sheet.erasing,
      onConfirm = { onIntent(SettingsIntent.ConfirmStartOver) },
      onDismiss = { onIntent(SettingsIntent.CancelStartOver) },
    )
  }
}

internal fun List<RowAtWork>.withoutPage(selected: NavKey?): List<RowAtWork> =
  filterNot { ConnectionRoute.Saved(it.row.id) == selected }
