package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import dev.marzahn.gloriana.logic.settings.Tab

@Composable
internal fun RecordShownTabs(navigator: ShellNavigator, recordTab: (Tab) -> Unit) {
  val record by rememberUpdatedState(recordTab)
  LaunchedEffect(navigator) {
    snapshotFlow { navigator.current.tab }.collect { record(it) }
  }
}
