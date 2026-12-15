package dev.marzahn.gloriana.ui.lorebooks

import androidx.lifecycle.viewModelScope
import androidx.paging.map
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.logic.search.LorebookSearchQuery
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.folders.LibraryListSearch
import dev.marzahn.gloriana.ui.folders.LibraryListSort
import dev.marzahn.gloriana.ui.folders.LibraryListStores
import dev.marzahn.gloriana.ui.folders.LibraryListTarget
import dev.marzahn.gloriana.ui.folders.LibraryListViewModel
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class LorebooksViewModel(
  places: LorebookPlacesReads,
  private val commands: LorebookCommands,
  sessions: LorebookSessions,
  private val exports: LorebookExports,
  librarySearch: LibrarySearch,
  folderRepository: FolderRepository,
  tags: TagRepository,
  favourites: FavouriteRepository,
  sorts: LibrarySorts,
  messages: AppMessages,
) : LibraryListViewModel<ListedLorebook, LorebookSort, LorebookSearchQuery, LorebookItem>(
  target = LibraryListTarget(
    kind = LibraryItemKind.Lorebook,
    favouriteKind = FavouriteKind.Lorebook,
    totalItems = places.lorebookCount(),
    exposeBrowseFavourites = true,
  ),
  stores = LibraryListStores(folderRepository, tags, favourites, messages),
  sort = LibraryListSort(
    initial = LorebookSort.NewestFirst,
    flow = sorts.sorts.map { it.lorebooks }.distinctUntilChanged(),
    onSet = sorts::setLorebookSort,
  ),
  search = LibraryListSearch(
    buildQuery = { filter, folderId ->
      LorebookSearchQuery(
        text = filter.searchText,
        includeTagIds = filter.includeTagIds,
        excludeTagIds = filter.excludeTagIds,
        folderId = folderId,
        favouritesOnly = filter.favouritesOnly,
        sort = filter.sort,
      )
    },
    searchPage = librarySearch::lorebooks,
    count = librarySearch::lorebookCount,
    enrich = { pages, _ ->
      pages.combine(places.placesByLorebook().catch { emit(emptyMap()) }) { pagingData, byLorebook ->
        pagingData.map { item -> ListedLorebook(item, byLorebook[item.id] ?: LorebookPlaces.Nowhere) }
      }
    },
  ),
) {
  private val reads = MutableStateFlow(0)

  override val listing: StateFlow<Listing<ListedLorebook>> = reads.flatMapLatest {
    inCurrentFolder(places::inFolder)
      .combine(sessions.storedWork.rowWork) { lorebooks, work -> Listing.Loaded(lorebooks, defaultId = null, work) }
      .onStart<Listing<ListedLorebook>> { emit(Listing.Loading) }
      .catch { emit(Listing.CouldNotLoad) }
  }.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  override val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  val exportStates: StateFlow<Map<Uuid, ExportState>> = exports.runs.all

  override fun focused(delete: Deleted) = commands.deletions.handled(delete)

  override fun retry() = reads.update { it + 1 }

  fun on(action: RowAction.Delete) = commands.deletes.on(action)

  fun export(id: Uuid, target: SaveTarget) = exports.start(id, target)

  fun dismissExport(id: Uuid) = exports.runs.dismiss(id)
}
