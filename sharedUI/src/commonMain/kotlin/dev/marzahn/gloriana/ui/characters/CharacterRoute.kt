package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

sealed interface EditedCharacter : EditedItem {
  val pictureId: Uuid

  fun page(from: LibraryPageFrom): CharacterPageRoute

  data class Stored(val id: Uuid) : EditedCharacter {
    override val pictureId: Uuid get() = id
    override fun page(from: LibraryPageFrom): CharacterPageRoute = CharacterRoute(id, from)
  }

  data class New(val opening: Opening, val targetFolderId: Uuid? = null) : EditedCharacter {
    override val pictureId: Uuid get() = opening.id
    override fun page(from: LibraryPageFrom): CharacterPageRoute =
      NewCharacterRoute(opening, targetFolderId, from = from)
  }
}

sealed interface CharacterPageRoute : ItemPageRoute, FullWidthDetailRoute {
  override val edited: EditedCharacter
  val from: LibraryPageFrom
  val folderName: String? get() = null
  val targetFolderId: Uuid? get() = null
}

@Serializable
data class CharacterRoute(
  val id: Uuid,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
  override val folderName: String? = null,
) : CharacterPageRoute {
  override val edited: EditedCharacter get() = EditedCharacter.Stored(id)
}

@Serializable
data class NewCharacterRoute(
  val opening: Opening,
  override val targetFolderId: Uuid? = null,
  override val folderName: String? = null,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
) : CharacterPageRoute {
  override val edited: EditedCharacter get() = EditedCharacter.New(opening, targetFolderId)
}

fun ShellNavigator.writeCharacter(
  ids: IdFactory,
  folderId: Uuid? = null,
  folderName: String? = null,
  from: LibraryPageFrom = LibraryPageFrom.Library,
) {
  replaceTop(from.destination, NewCharacterRoute(Opening.fresh(ids), folderId, folderName, from))
}

fun ShellNavigator.showLibrary(then: () -> Unit = {}) = showLibraryKind(LibraryKind.Characters, then)

fun ShellNavigator.openCharacter(id: Uuid) {
  showLibraryKind(LibraryKind.Characters) { push(CharacterRoute(id), Destination.Library) }
}

fun ShellNavigator.openCharacterFromChat(id: Uuid) {
  push(CharacterRoute(id, LibraryPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickCharacter(id: Uuid, folderName: String? = null) {
  replaceTop(Destination.Library, CharacterRoute(id, folderName = folderName))
}
