package dev.marzahn.gloriana.ui.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

class LibraryListTarget(
  val kind: LibraryItemKind,
  val favouriteKind: FavouriteKind,
  val totalItems: Flow<Int>,
  val exposeBrowseFavourites: Boolean = false,
)

class LibraryListStores(
  val folders: FolderRepository,
  val tags: TagRepository,
  val favourites: FavouriteRepository,
  val messages: AppMessages,
)

class LibraryListSort<Sort>(
  val initial: Sort,
  val flow: Flow<Sort>,
  val onSet: (Sort) -> Unit,
  val lorebookFilter: HasLorebookFilter? = null,
)

class LibraryListSearch<Sort, Query : Any, RawItem : Any, Item : Any>(
  val buildQuery: (LibraryFilterState<Sort>, Uuid?) -> Query,
  val searchPage: (Query) -> Flow<PagingData<RawItem>>,
  val count: (Query) -> Flow<Int>,
  val enrich: (Flow<PagingData<RawItem>>, Flow<Set<Uuid>>) -> Flow<PagingData<Item>>,
)

@OptIn(ExperimentalCoroutinesApi::class)
abstract class LibraryListViewModel<Item : Any, Sort, Query : Any, RawItem : Any>(
  private val target: LibraryListTarget,
  private val stores: LibraryListStores,
  sort: LibraryListSort<Sort>,
  search: LibraryListSearch<Sort, Query, RawItem, Item>,
) : ViewModel() {
  val folders = LibraryFolderController(target.kind, stores.folders, stores.messages, viewModelScope)
  val filters = LibraryFilterController(
    sort = sort.flow,
    onSetSort = sort.onSet,
    lorebookFilter = sort.lorebookFilter,
  )

  private val folderReads =
    LibraryFolderReads(target.kind, stores.folders, target.totalItems, viewModelScope)

  private val favouriteReads = FavouriteReads(target.favouriteKind, stores.favourites, viewModelScope)

  protected val favouriteIds: Flow<Set<Uuid>> = favouriteReads.ids

  private val searchQuery: Flow<Query?> = filters.searchQuery(folders.openFolderId, search.buildQuery)

  val searchResults: Flow<PagingData<Item>> = search.enrich(
    searchQuery
      .flatMapLatest { query ->
        if (query == null) flowOf(PagingData.empty()) else search.searchPage(query).fallingBackTo(PagingData.empty())
      }
      .cachedIn(viewModelScope),
    favouriteIds,
  )

  val searchCount = SearchCount(searchQuery, viewModelScope, search.count)

  val listTags: StateFlow<List<TagWithCount>> = stores.tags.tagsWithCounts(target.kind)
    .fallingBackTo(emptyList())
    .stateIn(viewModelScope, WhileCollected, emptyList())

  val browseState: StateFlow<LibraryBrowseState<Sort>> = libraryBrowseState(
    controller = folders,
    storedFolders = folderReads.folders,
    filters = filters,
    searchCount = searchCount.matches,
    favouriteIds = if (target.exposeBrowseFavourites) favouriteIds else flowOf(emptySet()),
  ).stateIn(
    viewModelScope,
    WhileCollected,
    LibraryBrowseState(LibraryFilterState(sort.initial, hasLorebook = sort.lorebookFilter?.state?.value)),
  )

  abstract val listing: StateFlow<Listing<Item>>
  abstract val lastDeleted: StateFlow<Deleted?>

  abstract fun focused(delete: Deleted)
  protected abstract fun retryItems()

  fun retry() {
    folderReads.retry()
    favouriteReads.retry()
    retryItems()
  }

  protected fun Flow<Listing<Item>>.withFolders(): StateFlow<Listing<Item>> =
    folderReads.loadedWith(this).stateIn(viewModelScope, WhileCollected, Listing.Loading)

  fun folderOf(itemId: Uuid): Flow<Uuid?> =
    stores.folders.folderOf(target.kind, itemId).fallingBackTo(null)

  fun resetOnReselect() {
    folders.open(null)
    filters.resetAll()
  }

  protected fun <T> inCurrentFolder(load: (folderId: Uuid?, sort: Sort) -> Flow<T>): Flow<T> =
    combine(folders.openFolderId, filters.sort, ::Pair)
      .flatMapLatest { (folderId, currentSort) -> load(folderId, currentSort) }
}
