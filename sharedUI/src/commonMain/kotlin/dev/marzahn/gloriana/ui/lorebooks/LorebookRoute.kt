package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

sealed interface EditedLorebook : EditedItem {
  val id: Uuid

  data class Stored(override val id: Uuid) : EditedLorebook

  data class New(val opening: Opening, val targetFolderId: Uuid? = null) : EditedLorebook {
    override val id: Uuid get() = opening.id
  }
}

sealed interface LorebookPart : ItemPageRoute, FullWidthDetailRoute {
  override val edited: EditedLorebook
  val from: LibraryPageFrom
  val folderName: String? get() = null
}

@Serializable
sealed interface LorebookPageRoute : LorebookPart

@Serializable
data class LorebookRoute(
  val id: Uuid,
  override val from: LibraryPageFrom = LibraryPageFrom.Library,
  override val folderName: String? = null,
) : LorebookPageRoute, SharedContainerRoute {
  override val edited: EditedLorebook get() = EditedLorebook.Stored(id)
  override val sharedContainerKey: String get() = SharedItem.lorebook(id).containerKey
}

@Serializable
data class NewLorebookRoute(
  val opening: Opening,
  val targetFolderId: Uuid? = null,
  override val folderName: String? = null,
) : LorebookPageRoute {
  override val edited: EditedLorebook get() = EditedLorebook.New(opening, targetFolderId)
  override val from: LibraryPageFrom get() = LibraryPageFrom.Library
}

@Serializable
data class LorebookEntryRoute(val lorebook: LorebookPageRoute, val entryId: Uuid) : LorebookPart {
  override val edited: EditedLorebook get() = lorebook.edited
  override val from: LibraryPageFrom get() = lorebook.from
  override val folderName: String? get() = lorebook.folderName
}

fun LorebookPageRoute.entryRoute(entryId: Uuid): LorebookEntryRoute = LorebookEntryRoute(this, entryId)

val LorebookPart.page: LorebookPageRoute
  get() = when (this) {
    is LorebookEntryRoute -> lorebook
    is LorebookPageRoute -> this
  }

internal fun LorebookPart.onPage(page: LorebookPageRoute): LorebookPart = when (this) {
  is LorebookEntryRoute -> page.entryRoute(entryId)
  is LorebookPageRoute -> page
}

fun ShellNavigator.showLorebooks() = showLibraryKind(LibraryKind.Lorebooks)

fun ShellNavigator.openLorebook(id: Uuid) {
  showLibraryKind(LibraryKind.Lorebooks) { push(LorebookRoute(id), Destination.Library) }
}

fun ShellNavigator.openLorebookFromChat(id: Uuid) {
  push(LorebookRoute(id, LibraryPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickLorebook(id: Uuid, folderName: String? = null) {
  replaceTop(Destination.Library, LorebookRoute(id, folderName = folderName))
}

fun ShellNavigator.createLorebook(ids: IdFactory, folderId: Uuid? = null, folderName: String? = null) {
  replaceTop(Destination.Library, NewLorebookRoute(Opening.fresh(ids), folderId, folderName))
}

fun ShellNavigator.shownLorebook(): Uuid? =
  stack(Destination.Library).filterIsInstance<LorebookRoute>().firstOrNull()?.id

fun ShellNavigator.lorebookPageInDetail(): Uuid? = (detailPage(Destination.Library) as? LorebookRoute)?.id
