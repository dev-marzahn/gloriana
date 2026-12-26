package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.connections.StartOverConfirmation
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import kotlin.uuid.Uuid

@Composable
internal fun SettingsSheets(state: SettingsState, pageInDetail: Uuid?, onIntent: (SettingsIntent) -> Unit) {
  RowDeleteQuestions(state.rowsAtWork(pageInDetail), StoredConnections) { onIntent(SettingsIntent.Row(it)) }
  state.keys.unlock?.let { prompt -> UnlockPromptSheet(prompt) { onIntent(SettingsIntent.Passphrase(it)) } }
  state.keys.startOver?.let { sheet ->
    StartOverConfirmation(
      connections = sheet.holding,
      erasing = sheet.erasing,
      onConfirm = { onIntent(SettingsIntent.ConfirmStartOver) },
      onDismiss = { onIntent(SettingsIntent.CancelStartOver) },
    )
  }
  PreferenceSheets(state.preferences, onIntent)
}

@Composable
private fun PreferenceSheets(preferences: ShownPreferences, onIntent: (PreferenceIntent) -> Unit) {
  preferences.appearance.sheet?.let { choice ->
    AppearanceChoiceSheet(
      current = preferences.appearance.current,
      choice = choice,
      onPick = { onIntent(PreferenceIntent.AppearanceSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(PreferenceIntent.AppearanceSheet(ChoiceSheetIntent.Close)) },
    )
  }
  preferences.startTab.sheet?.let { choice ->
    StartTabChoiceSheet(
      current = preferences.startTab.current,
      choice = choice,
      onPick = { onIntent(PreferenceIntent.StartTabSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(PreferenceIntent.StartTabSheet(ChoiceSheetIntent.Close)) },
    )
  }
  preferences.javaScriptLevel.sheet?.let { choice ->
    JavaScriptLevelChoiceSheet(
      current = preferences.javaScriptLevel.current,
      choice = choice,
      gateBlocked = preferences.javaScriptGateBlocked,
      onPick = { onIntent(PreferenceIntent.JavaScriptSheet(ChoiceSheetIntent.Pick(it))) },
      onDismiss = { onIntent(PreferenceIntent.JavaScriptSheet(ChoiceSheetIntent.Close)) },
    )
  }
}
