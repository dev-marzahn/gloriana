package dev.marzahn.gloriana.ui.characters

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.back_to_chat
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

enum class CharacterPageFrom(val destination: Destination, val backLabel: StringResource) {
  Library(Destination.Library, Res.string.all_characters),
  Chat(Destination.Chats, Res.string.back_to_chat),
}

sealed interface EditedCharacter {
  val pictureId: Uuid

  data class Stored(val id: Uuid) : EditedCharacter {
    override val pictureId: Uuid get() = id
  }

  data class New(val opening: Opening) : EditedCharacter {
    override val pictureId: Uuid get() = opening.id
  }
}

sealed interface CharacterPageRoute : NavKey {
  val edited: EditedCharacter
  val from: CharacterPageFrom
}

@Serializable
data class CharacterRoute(
  val id: Uuid,
  override val from: CharacterPageFrom = CharacterPageFrom.Library,
) : CharacterPageRoute {
  override val edited: EditedCharacter get() = EditedCharacter.Stored(id)
}

@Serializable
data class NewCharacterRoute(val opening: Opening) : CharacterPageRoute {
  override val edited: EditedCharacter get() = EditedCharacter.New(opening)

  override val from: CharacterPageFrom get() = CharacterPageFrom.Library
}

fun ShellNavigator.writeCharacter(ids: IdFactory) {
  replaceTop(Destination.Library, NewCharacterRoute(Opening.fresh(ids)))
}

fun ShellNavigator.showLibrary(then: () -> Unit = {}) = showLibraryKind(LibraryKind.Characters, then)

fun ShellNavigator.openCharacter(id: Uuid) {
  showLibraryKind(LibraryKind.Characters) { push(CharacterRoute(id), Destination.Library) }
}

fun ShellNavigator.openCharacterFromChat(id: Uuid) {
  push(CharacterRoute(id, CharacterPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickCharacter(id: Uuid) {
  replaceTop(Destination.Library, CharacterRoute(id))
}
