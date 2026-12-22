package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class LibraryBrowseActions<Sort>(
  val header: LibraryHeaderActions<Sort> = LibraryHeaderActions(),
  val onNewFolder: () -> Unit = {},
  val onSearchEverywhere: () -> Unit = {},
  val onRetrySearch: () -> Unit = {},
  val onGoUpFolder: () -> Unit = {},
)

class LibraryListSpec<Item : Any, Sort>(
  val kind: LibraryItemKind,
  val copy: LibraryFolderCopy,
  val sortOptions: List<Pair<Sort, StringResource>>,
  val errorHeadline: StringResource,
  val errorDetail: StringResource,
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
  val searchResults = viewModel.searchResults.collectAsLazyPagingItems()
  val navigator = LocalShellNavigator.current
  var tagsPickerOpen by rememberSaveable { mutableStateOf(false) }
  var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }
  val openFolder = browse.openFolder

  LaunchedEffect(navigator.reselections) {
    if (navigator.reselections > 0 && navigator.current == Destination.Library) viewModel.resetOnReselect()
  }
  val backEnabled = openFolder != null && navigator.atRoot &&
    folderDialog == null && deletePreview == null && !tagsPickerOpen
  NavigationBackHandler(
    rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = backEnabled,
    onBackCompleted = { viewModel.folders.goUp() },
  )
  val browseActions = libraryBrowseActions(
    folders = viewModel.folders,
    filters = viewModel.filters,
    openFolder = openFolder,
    onRetrySearch = { viewModel.searchCount.retryWith(searchResults) },
    onOpenTags = { tagsPickerOpen = true },
    onOpenDialog = { folderDialog = it },
  )
  content(
    LibraryListHostState(
      listing = listing,
      browse = browse,
      searchResults = searchResults,
      browseActions = browseActions,
      focus = DeleteFocus(deleted, viewModel::focused),
      onOpenDialog = { folderDialog = it },
    ),
  )
  val listedCount = (listing as? Listing.Loaded)?.items?.size ?: 0
  val tagsResultCount = tagsFilterResultCount(browse.filters.isSearchingOrFiltering, browse.searchCount, listedCount)
  LibraryListOverlays(
    viewModel.folders, viewModel.filters, copy, tags, browse, tagsResultCount,
    folderDialog, tagsPickerOpen, { folderDialog = it }, { tagsPickerOpen = false },
  )
}

private fun <Sort> libraryBrowseActions(
  folders: LibraryFolderController,
  filters: LibraryFilterController<Sort>,
  openFolder: Folder?,
  onRetrySearch: () -> Unit,
  onOpenTags: () -> Unit,
  onOpenDialog: (FolderDialog) -> Unit,
) = LibraryBrowseActions(
  header = LibraryHeaderActions(
    onSearchChange = filters::setSearchText,
    onSort = filters::setSort,
    onToggleFavourites = filters::toggleFavourites,
    onOpenTags = onOpenTags,
    onToggleHasLorebook = filters.lorebookFilter?.let { it::toggle },
    onClearFilters = filters::clearFilters,
    onOpenFolder = folders::open,
    onRenameFolder = { folder ->
      folders.clearError()
      onOpenDialog(FolderDialog.Rename(folder))
    },
    onMoveFolder = { folder -> onOpenDialog(FolderDialog.MoveFolder(folder)) },
    onDeleteFolder = folders::requestDelete,
    onRetryDeleteFolder = folders::requestDelete,
  ),
  onNewFolder = {
    folders.clearError()
    onOpenDialog(FolderDialog.New(parent = openFolder))
  },
  onSearchEverywhere = { folders.open(null) },
  onRetrySearch = onRetrySearch,
  onGoUpFolder = { folders.goUp() },
)

fun <Scope : LazyListScope, Item : Any, Sort> Scope.libraryListBody(
  listing: Listing<Item>,
  context: LibraryListContext<Item, Sort>,
  callbacks: LibraryListRowCallbacks,
  notes: Scope.(Listing.Loaded<Item>) -> Unit,
  browseItems: Scope.(Listing.Loaded<Item>) -> Unit,
  searchRow: @Composable LazyItemScope.(Item) -> Unit,
) {
  when (listing) {
    Listing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
    Listing.CouldNotLoad -> item(key = "error") {
      RetryNote(
        stringResource(context.spec.errorHeadline),
        context.spec.errorDetail,
        modifier = Modifier.padding(horizontal = drawnBoxInset(context.density)),
        onRetry = callbacks.onRetry,
      )
    }
    is Listing.Loaded -> {
      librarySearchAndFolderHeader(
        context.browse,
        context.spec.copy,
        context.spec.sortOptions,
        context.density,
        context.browseActions.header,
        context.searchFocus,
      )
      notes(listing)
      val searchResults = context.searchResults
      if (context.browse.filters.isSearchingOrFiltering && searchResults != null) {
        librarySearchRows(context, searchResults, searchRow)
      } else {
        libraryBrowseFolders(context)
        browseItems(listing)
        libraryBrowseFooter(context, listing.items.isEmpty(), callbacks)
      }
    }
  }
}

private fun <Item : Any, Sort> LazyListScope.libraryBrowseFolders(context: LibraryListContext<Item, Sort>) {
  val header = context.browseActions.header
  items(context.browse.folders, key = { "folder-${it.folder.id}" }) { folderRow ->
    FolderListRow(
      item = folderRow,
      kind = context.spec.kind,
      density = context.density,
      onOpen = header.onOpenFolder,
      onRename = header.onRenameFolder,
      onMove = header.onMoveFolder,
      onDelete = header.onDeleteFolder,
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
        Modifier.listMotion(this)
          .padding(top = GlorianaTheme.spacing.s8)
          .padding(horizontal = drawnBoxInset(context.density))
          .then(callbacks.focusModifier(ADD_ROW_KEY)),
        context.density,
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
        onClearFilters = context.browseActions.header.onClearFilters,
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
