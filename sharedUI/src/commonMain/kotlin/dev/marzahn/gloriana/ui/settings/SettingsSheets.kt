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
  state.appearanceChoice?.let { choice ->
    AppearanceChoiceSheet(
      current = state.appearance,
      choice = choice,
      onPick = { onIntent(SettingsIntent.AppearanceSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(SettingsIntent.AppearanceSheet(ChoiceSheetIntent.Close)) },
    )
  }
  state.startTabChoice?.let { choice ->
    StartTabChoiceSheet(
      current = state.startTab,
      choice = choice,
      onPick = { onIntent(SettingsIntent.StartTabSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(SettingsIntent.StartTabSheet(ChoiceSheetIntent.Close)) },
    )
  }
  state.javaScriptChoice?.let { choice ->
    JavaScriptLevelChoiceSheet(
      current = state.javaScriptLevel,
      choice = choice,
      gateBlocked = state.javaScriptGateBlocked,
      onPick = { onIntent(SettingsIntent.JavaScriptSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(SettingsIntent.JavaScriptSheet(ChoiceSheetIntent.Close)) },
    )
  }
}
