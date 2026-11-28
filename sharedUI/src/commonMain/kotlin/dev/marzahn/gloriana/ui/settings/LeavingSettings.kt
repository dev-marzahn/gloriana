package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionSessions
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import kotlinx.coroutines.flow.filter
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Composable
fun RowWorkClosesOnLeavingSettings(navigator: ShellNavigator) {
  val sessions: ConnectionSessions = koinInject()
  LaunchedEffect(navigator, sessions) {
    snapshotFlow { navigator.current }.filter { it != Destination.Settings }.collect {
      sessions.closedExcept(navigator.openConnectionPages())
    }
  }
}

private fun ShellNavigator.openConnectionPages(): Set<Uuid> =
  stack(Destination.Settings).filterIsInstance<ConnectionRoute.Saved>().map { it.id }.toSet()
