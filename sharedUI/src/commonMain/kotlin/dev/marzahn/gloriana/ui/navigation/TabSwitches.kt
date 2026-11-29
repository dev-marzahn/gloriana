package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import dev.marzahn.gloriana.logic.settings.Tab
import kotlinx.coroutines.flow.drop

@Composable
internal fun RecordTabSwitches(navigator: ShellNavigator, onSwitch: (Tab) -> Unit) {
  val record by rememberUpdatedState(onSwitch)
  LaunchedEffect(navigator) {
    snapshotFlow { navigator.current }.drop(1).collect { record(it.tab) }
  }
}
