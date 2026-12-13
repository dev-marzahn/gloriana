package dev.marzahn.gloriana.ui.janitor

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object JanitorBrowseRoute : NavKey

fun ShellNavigator.openJanitorBrowse(then: () -> Unit = {}) {
  if (stack(Destination.Library).lastOrNull() == JanitorBrowseRoute) {
    select(Destination.Library)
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
    select(Destination.Library)
    push(CharacterRoute(id), Destination.Library)
  } else {
    showLibraryKind(LibraryKind.Characters) {
      push(CharacterRoute(id), Destination.Library)
    }
  }
}
