package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.knownTagsIn
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

class LibraryOrganiser(
  private val folders: FolderRepository,
  private val tags: TagRepository,
  private val favourites: FavouriteRepository,
  private val messages: AppMessages,
) {
  fun knownTags(scope: CoroutineScope): StateFlow<KnownTags> = tags.knownTagsIn(scope)

  fun tagsOnItems(kind: LibraryItemKind, scope: CoroutineScope): StateFlow<List<TagWithCount>> =
    tags.tagsWithCounts(kind).fallingBackTo(emptyList()).stateIn(scope, WhileCollected, emptyList())

  fun pageFavourite(kind: FavouriteKind, storedItem: Flow<Uuid?>, scope: CoroutineScope) =
    PageFavouriteController(kind, storedItem, favourites, messages, scope)

  fun favouriteReads(kind: FavouriteKind, scope: CoroutineScope) = FavouriteReads(kind, favourites, scope)

  fun itemMover(kind: LibraryItemKind, scope: CoroutineScope) = ItemFolderMover(kind, folders, messages, scope)

  fun folderController(kind: LibraryItemKind, scope: CoroutineScope) =
    LibraryFolderController(kind, folders, messages, scope)

  fun folderReads(kind: LibraryItemKind, totalItems: Flow<Int>, scope: CoroutineScope) =
    LibraryFolderReads(kind, folders, totalItems, scope)
}
