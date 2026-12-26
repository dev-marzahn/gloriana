package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.FilterChipPicker
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.LoadErrorCopy
import dev.marzahn.gloriana.ui.lists.couldNotLoadNote
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loadingRows
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OnReselect
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class LibraryBrowseActions<Sort>(
  val header: LibraryHeaderActions<Sort>,
  val onSearchEverywhere: () -> Unit = {},
  val onRetrySearch: () -> Unit = {},
) {
  val onNewFolder: () -> Unit get() = header.folders.onNewFolder
  val onGoUpFolder: () -> Unit get() = header.folders.onGoUpFolder
}

class LibraryListSpec<Item : Any, Sort>(
  val kind: LibraryItemKind,
  val copy: LibraryFolderCopy,
  val sortOptions: List<Pair<Sort, StringResource>>,
  val error: LoadErrorCopy,
  val createLabel: StringResource,
  val itemId: (Item) -> Uuid,
)

class LibraryListContext<Item : Any, Sort>(
  val browse: LibraryBrowseState<Sort>,
  val spec: LibraryListSpec<Item, Sort>,
  val density: ListDensity,
  val browseActions: LibraryBrowseActions<Sort>,
  val searchFocus: FocusRequester,
  val searchResults: LazyPagingItems<Item>?,
)

class LibraryListRowCallbacks(
  val onRetry: () -> Unit,
  val onCreate: () -> Unit,
  val focusModifier: (String) -> Modifier,
  val showAddRow: Boolean = true,
)

class LibraryKindRows<Scope : LazyListScope, Item : Any>(
  val notes: Scope.(Listing.Loaded<Item>) -> Unit,
  val browsed: Scope.(Listing.Loaded<Item>) -> Unit,
  val found: @Composable LazyItemScope.(Item) -> Unit,
)

class LibraryListHostState<Item : Any, Sort>(
  val listing: Listing<Item>,
  val browse: LibraryBrowseState<Sort>,
  val searchResults: LazyPagingItems<Item>,
  val browseActions: LibraryBrowseActions<Sort>,
  val focus: DeleteFocus,
  val onOpenDialog: (FolderDialog) -> Unit,
)

@Composable
fun <Item : Any, Sort> LibraryListHost(
  viewModel: LibraryListViewModel<Item, Sort, *, *>,
  copy: LibraryFolderCopy,
  content: @Composable (LibraryListHostState<Item, Sort>) -> Unit,
) {
  val listing by viewModel.listing.collectAsStateWithLifecycle()
  val browse by viewModel.browseState.collectAsStateWithLifecycle()
  val tags by viewModel.listTags.collectAsStateWithLifecycle()
  val deletePreview by viewModel.folders.deletePreview.collectAsStateWithLifecycle()
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val searchResults = viewModel.searches.results.collectAsLazyPagingItems()
  val navigator = LocalShellNavigator.current
  val overlays = rememberLibraryOverlays()
  val openFolder = browse.openFolder

  OnReselect(Destination.Library, viewModel::resetOnReselect)
  val backEnabled = openFolder != null && navigator.atRoot && deletePreview == null && !overlays.anyOpen
  NavigationBackHandler(
    rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = backEnabled,
    onBackCompleted = { viewModel.folders.goUp() },
  )
  val browseActions = libraryBrowseActions(viewModel.folders, viewModel.filters, openFolder, overlays) {
    viewModel.searches.retryWith(searchResults)
  }
  content(
    LibraryListHostState(
      listing = listing,
      browse = browse,
      searchResults = searchResults,
      browseActions = browseActions,
      focus = DeleteFocus(deleted, viewModel::focused),
      onOpenDialog = { overlays.folderDialog = it },
    ),
  )
  val listedCount = (listing as? Listing.Loaded)?.items?.size ?: 0
  val tagsResultCount = tagsFilterResultCount(browse.filters.isSearchingOrFiltering, browse.searchCount, listedCount)
  LibraryListOverlays(viewModel.folders, viewModel.filters, copy, tags, browse.filters, tagsResultCount, overlays)
}

internal fun <Sort> libraryBrowseActions(
  folders: LibraryFolderController,
  filters: LibraryFilterController<Sort>,
  openFolder: Folder?,
  overlays: LibraryOverlays,
  onRetrySearch: () -> Unit,
) = LibraryBrowseActions(
  header = LibraryHeaderActions(
    onSearchChange = filters::setSearchText,
    filterRow = FilterRowActions(
      onSort = filters::setSort,
      onToggleFavourites = filters::toggleFavourites,
      tagsPicker = FilterChipPicker(overlays.tagsPickerOpen) { overlays.tagsPickerOpen = true },
      onToggleHasLorebook = filters.lorebookFilter?.let { it::toggle },
      onClearFilters = filters::clearFilters,
    ),
    folders = folderNavigationActions(folders, openFolder) { overlays.folderDialog = it },
  ),
  onSearchEverywhere = { folders.open(null) },
  onRetrySearch = onRetrySearch,
)

fun <Scope : LazyListScope, Item : Any, Sort> Scope.libraryListBody(
  listing: Listing<Item>,
  context: LibraryListContext<Item, Sort>,
  callbacks: LibraryListRowCallbacks,
  kindRows: LibraryKindRows<Scope, Item>,
) {
  when (listing) {
    Listing.Loading -> loadingRows()
    Listing.CouldNotLoad ->
      couldNotLoadNote(context.spec.error.headline, context.spec.error.detail, context.density, callbacks.onRetry)
    is Listing.Loaded -> {
      val browse = context.browse
      val copy = context.spec.copy
      listHeader(context.density) { gutter ->
        LibraryHeaderParts(
          LibrarySearchState(browse.filters, browse.totalItems, copy, context.spec.sortOptions),
          FolderBarState(copy.allLabel, browse.folderPath, browse.deleteFailedFolder),
          context.density,
          gutter,
          context.browseActions.header,
          context.searchFocus,
        )
      }
      kindRows.notes(this, listing)
      val searchResults = context.searchResults
      if (browse.filters.isSearchingOrFiltering && searchResults != null) {
        librarySearchRows(context, searchResults, kindRows.found)
      } else {
        folderRows(browse.folders, context.spec.kind, context.density, context.browseActions.header.folders)
        kindRows.browsed(this, listing)
        libraryBrowseFooter(context, listing.items.isEmpty(), callbacks)
      }
    }
  }
}

internal fun LazyListScope.folderRows(
  folders: List<FolderRow>,
  kind: LibraryItemKind,
  density: ListDensity,
  actions: FolderNavigationActions,
) {
  items(folders, key = { "folder-${it.folder.id}" }) { folderRow ->
    FolderListRow(
      item = folderRow,
      kind = kind,
      density = density,
      onOpen = actions.onOpenFolder,
      onRename = actions.onRenameFolder,
      onMove = actions.onMoveFolder,
      onDelete = actions.onDeleteFolder,
      modifier = Modifier.listMotion(this),
    )
  }
}

private fun <Item : Any, Sort> LazyListScope.libraryBrowseFooter(
  context: LibraryListContext<Item, Sort>,
  itemsEmpty: Boolean,
  callbacks: LibraryListRowCallbacks,
) {
  val openFolder = context.browse.openFolder
  if (openFolder != null && context.browse.folders.isEmpty() && itemsEmpty) {
    item(key = "folder-empty") {
      EmptyFolderText(
        context.spec.copy.emptyFolder,
        openFolder.name,
        Modifier.padding(horizontal = drawnBoxInset(context.density)),
      )
    }
  }
  if (callbacks.showAddRow) {
    item(key = ADD_ROW_KEY) {
      AddRow(
        stringResource(context.spec.createLabel),
        callbacks.onCreate,
        AddRowSize.forDensity(context.density),
        Modifier.listMotion(this)
          .padding(top = GlorianaTheme.spacing.s8)
          .padding(horizontal = drawnBoxInset(context.density))
          .then(callbacks.focusModifier(ADD_ROW_KEY)),
      )
    }
  }
}

private fun <Item : Any, Sort> LazyListScope.librarySearchRows(
  context: LibraryListContext<Item, Sort>,
  searchResults: LazyPagingItems<Item>,
  searchRow: @Composable LazyItemScope.(Item) -> Unit,
) {
  val browse = context.browse
  val copy = context.spec.copy
  val isLoading = searchResults.loadState.refresh is LoadState.Loading
  val isError = searchResults.failedBeforeItsRows
  item(key = "search-count") {
    LibrarySearchCountBanner(
      strings = copy.searchCount,
      count = browse.searchCount,
      openFolder = browse.openFolder,
      openFolderHasSubFolders = browse.openFolderHasSubFolders,
      isLoading = isLoading,
      modifier = Modifier.padding(horizontal = drawnBoxInset(context.density)),
    )
  }
  if (isError) searchFailedRow(context, key = "search-error")
  if (!isLoading && !isError && searchResults.itemCount == 0) {
    item(key = "search-no-match") {
      SearchNoMatchBlock(
        message = libraryNoMatchMessage(
          copy.noMatch,
          browse.openFolder,
          browse.filters.searchText,
          browse.filters.hasFilters,
        ),
        hasFilters = browse.filters.hasFilters,
        inFolder = browse.openFolder != null,
        onClearFilters = context.browseActions.header.filterRow.onClearFilters,
        onSearchEverywhere = context.browseActions.onSearchEverywhere,
        modifier = Modifier.padding(horizontal = drawnBoxInset(context.density)),
      )
    }
  } else {
    items(
      count = searchResults.itemCount,
      key = { index -> searchResults.peek(index)?.let(context.spec.itemId)?.toString() ?: "search-$index" },
    ) { index ->
      val item = searchResults[index]
      if (item != null) searchRow(item)
    }
  }
  if (searchResults.failedAfterItsRows) searchFailedRow(context, key = "search-more-error")
}

private fun LazyListScope.searchFailedRow(context: LibraryListContext<*, *>, key: String) = item(key = key) {
  SearchFailedNote(
    onRetry = context.browseActions.onRetrySearch,
    modifier = Modifier.padding(horizontal = drawnBoxInset(context.density)),
  )
}
