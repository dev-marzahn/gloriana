package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

sealed interface EditedPersona : EditedItem {
  val id: Uuid

  data class Stored(override val id: Uuid) : EditedPersona

  data class New(val opening: Opening, val targetFolderId: Uuid? = null) : EditedPersona {
    override val id: Uuid get() = opening.id
  }
}

@Serializable
sealed interface PersonaRoute : ItemPageRoute, FullWidthDetailRoute {
  val avatarId: Uuid
  val from: LibraryPageFrom
  val folderName: String? get() = null
  override val edited: EditedPersona

  @Serializable
  data class Saved(
    val id: Uuid,
    override val from: LibraryPageFrom = LibraryPageFrom.Library,
    override val folderName: String? = null,
  ) : PersonaRoute, SharedContainerRoute {
    override val avatarId: Uuid get() = id
    override val edited: EditedPersona get() = EditedPersona.Stored(id)
    override val sharedContainerKey: String get() = SharedItem.persona(id).containerKey
  }

  @Serializable
  data class New(
    val opening: Opening,
    val targetFolderId: Uuid? = null,
    override val folderName: String? = null,
  ) : PersonaRoute {
    override val avatarId: Uuid get() = opening.id
    override val edited: EditedPersona get() = EditedPersona.New(opening, targetFolderId)
    override val from: LibraryPageFrom get() = LibraryPageFrom.Library
  }
}

fun ShellNavigator.openPersonaFromChat(id: Uuid) {
  push(PersonaRoute.Saved(id, LibraryPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickPersona(id: Uuid, folderName: String? = null) {
  replaceTop(Destination.Library, PersonaRoute.Saved(id, folderName = folderName))
}

fun ShellNavigator.createPersona(ids: IdFactory, folderId: Uuid? = null, folderName: String? = null) {
  replaceTop(Destination.Library, PersonaRoute.New(Opening.fresh(ids), folderId, folderName))
}

fun ShellNavigator.shownPersona(): Uuid? =
  stack(Destination.Library).filterIsInstance<PersonaRoute.Saved>().firstOrNull()?.id

fun ShellNavigator.personaPageInDetail(): Uuid? = (detailPage(Destination.Library) as? PersonaRoute.Saved)?.id
