package dev.marzahn.gloriana.ui.itempages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.editsSameDraftAs
import dev.marzahn.gloriana.ui.navigation.showsAnywhere

@Composable
fun ItemPageEffects(
  destination: Destination,
  route: NavKey,
  shownRoute: NavKey?,
  leaving: PageLeaving,
  onClose: () -> Unit,
  gone: Boolean = false,
) {
  val navigator = LocalShellNavigator.current
  CloseWhenGone(destination, route, gone)
  val savedRoute = shownRoute?.takeIf { it != route }
  LaunchedEffect(savedRoute) {
    savedRoute?.let { navigator.replaceWithoutAsking(destination, shown = route, with = it) }
  }
  CloseSessionOffScreen(route, onClose)
  GuardLeaving(route, leaving)
}

@Composable
fun CloseWhenGone(destination: Destination, route: NavKey, gone: Boolean) {
  val navigator = LocalShellNavigator.current
  LaunchedEffect(gone) {
    if (gone) navigator.closeWithoutAsking(destination, route)
  }
}

@Composable
fun CloseSessionOffScreen(route: NavKey, onClose: () -> Unit) {
  val navigator = LocalShellNavigator.current
  val close by rememberUpdatedState(onClose)
  DisposableEffect(route) {
    onDispose { if (!navigator.showsAnywhere { it.editsSameDraftAs(route) }) close() }
  }
}

@Composable
fun GuardLeaving(route: NavKey, leaving: PageLeaving) {
  GuardUnsavedChanges(route) {
    leaving.copy?.takeIf { leaving.losesEdits() }?.page(leaving.discard)
  }
}
