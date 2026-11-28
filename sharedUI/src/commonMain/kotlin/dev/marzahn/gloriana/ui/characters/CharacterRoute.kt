package dev.marzahn.gloriana.ui.characters

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class CharacterRoute(val id: Uuid) : NavKey

fun ShellNavigator.showLibrary(then: () -> Unit = {}) = showLibraryKind(LibraryKind.Characters, then)

fun ShellNavigator.openCharacter(id: Uuid) {
  showLibraryKind(LibraryKind.Characters) { push(CharacterRoute(id), Destination.Library) }
}

fun ShellNavigator.pickCharacter(id: Uuid) {
  replaceTop(Destination.Library, CharacterRoute(id))
}
