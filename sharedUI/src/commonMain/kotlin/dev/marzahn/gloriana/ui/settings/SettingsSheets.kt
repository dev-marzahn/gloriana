package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.connections.StartOverConfirmation
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import kotlin.uuid.Uuid

@Composable
internal fun SettingsSheets(state: SettingsState, pageInDetail: Uuid?, onIntent: (SettingsIntent) -> Unit) {
  RowDeleteQuestions(state.rowsAtWork(pageInDetail), StoredConnections) { onIntent(SettingsIntent.Row(it)) }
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
