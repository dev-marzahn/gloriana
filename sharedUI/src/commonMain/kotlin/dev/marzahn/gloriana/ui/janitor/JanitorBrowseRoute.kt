package dev.marzahn.gloriana.ui.janitor

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.connections.openPassphraseSettings
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInScreen
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.WideDialogRoute
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.navigation.show
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object JanitorBrowseRoute : FullWidthDetailRoute

@Serializable
data object JanitorSignInRoute : WideDialogRoute

@Composable
internal fun JanitorSignInRouteScreen() {
  val navigator = LocalShellNavigator.current
  val close = { navigator.closeWithoutAsking(Destination.Library, JanitorSignInRoute) }
  JanitorSignInScreen(
    onClose = close,
    onSignedIn = close,
    onNeedsPassphrase = {
      close()
      navigator.openPassphraseSettings()
    },
  )
}

fun ShellNavigator.openJanitorSignIn() {
  if (stack(Destination.Library).lastOrNull() != JanitorSignInRoute) {
    push(JanitorSignInRoute, Destination.Library)
  }
}

fun ShellNavigator.openJanitorBrowse(then: () -> Unit = {}) {
  if (stack(Destination.Library).lastOrNull() == JanitorBrowseRoute) {
    show(Destination.Library)
    then()
  } else {
    showLibraryKind(LibraryKind.Characters) {
      replaceTop(Destination.Library, JanitorBrowseRoute)
      then()
    }
  }
}

fun ShellNavigator.openImportedFromJanitor(id: Uuid) {
  if (JanitorBrowseRoute in stack(Destination.Library)) {
    show(Destination.Library)
    push(CharacterRoute(id), Destination.Library)
  } else {
    showLibraryKind(LibraryKind.Characters) {
      push(CharacterRoute(id), Destination.Library)
    }
  }
}
