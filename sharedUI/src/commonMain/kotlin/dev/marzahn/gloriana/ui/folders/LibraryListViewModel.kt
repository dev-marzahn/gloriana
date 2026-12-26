package dev.marzahn.gloriana.ui.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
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
  target: LibraryListTarget,
  organiser: LibraryOrganiser,
  sort: LibraryListSort<Sort>,
  search: LibraryListSearch<Sort, Query, RawItem, Item>,
) : ViewModel() {
  val folders = organiser.folderController(target.kind, viewModelScope)
  val filters = LibraryFilterController(
    sort = sort.flow,
    onSetSort = sort.onSet,
    lorebookFilter = sort.lorebookFilter,
  )

  private val folderReads = organiser.folderReads(target.kind, target.totalItems, viewModelScope)

  private val favouriteReads = organiser.favouriteReads(target.favouriteKind, viewModelScope)

  protected val favouriteIds: Flow<Set<Uuid>> = favouriteReads.ids

  val searches = LibrarySearchController(
    queries = filters.searchQuery(folders.openFolderId, search.buildQuery),
    scope = viewModelScope,
    pagesOf = search.searchPage,
    countOf = search.count,
    enrich = { pages -> search.enrich(pages, favouriteIds) },
  )

  val listTags: StateFlow<List<TagWithCount>> = organiser.tagsOnItems(target.kind, viewModelScope)

  val browseState: StateFlow<LibraryBrowseState<Sort>> = libraryBrowseState(
    controller = folders,
    storedFolders = folderReads.folders,
    filters = filters,
    searchCount = searches.count,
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

  fun resetOnReselect() {
    folders.open(null)
    filters.resetAll()
  }

  protected fun <T> inCurrentFolder(load: (folderId: Uuid?, sort: Sort) -> Flow<T>): Flow<T> =
    combine(folders.openFolderId, filters.sort, ::Pair)
      .flatMapLatest { (folderId, currentSort) -> load(folderId, currentSort) }
}
