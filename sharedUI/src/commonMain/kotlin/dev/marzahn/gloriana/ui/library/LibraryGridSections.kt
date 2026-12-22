package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.gridMotion
import dev.marzahn.gloriana.ui.folders.EmptyFolderText
import dev.marzahn.gloriana.ui.folders.FolderBarState
import dev.marzahn.gloriana.ui.folders.LibraryHeaderParts
import dev.marzahn.gloriana.ui.folders.LibrarySearchCountBanner
import dev.marzahn.gloriana.ui.folders.LibrarySearchState
import dev.marzahn.gloriana.ui.folders.SearchFailedNote
import dev.marzahn.gloriana.ui.folders.SearchNoMatchBlock
import dev.marzahn.gloriana.ui.folders.failedAfterItsRows
import dev.marzahn.gloriana.ui.folders.failedBeforeItsRows
import dev.marzahn.gloriana.ui.folders.gridHeader
import dev.marzahn.gloriana.ui.folders.libraryNoMatchMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_empty_characters
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.import_background_refused
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import kotlin.uuid.Uuid

private val CharacterSortOptions = listOf(
  CharacterSort.NewestFirst to Res.string.sort_newest_first,
  CharacterSort.Name to Res.string.sort_name,
  CharacterSort.LastChatted to Res.string.sort_last_chatted,
)

internal fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) {
  item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

internal fun LazyGridScope.shownLibraryGrid(
  state: LibraryState.Shown,
  metrics: TileMetrics,
  actions: LibraryActions,
  selected: Uuid?,
  searchFocus: FocusRequester,
  searchResults: LazyPagingItems<CharacterTile>?,
) {
  val density = if (metrics.inPane) ListDensity.Pane else ListDensity.Screen
  gridHeader(density) { gutter ->
    LibraryHeaderParts(
      LibrarySearchState(state.filters, state.totalCharacters, CharactersFolderCopy, CharacterSortOptions),
      FolderBarState(CharactersFolderCopy.allLabel, state.folderPath, state.deleteFailedFolder),
      density,
      gutter,
      actions.browse.header,
      searchFocus,
    )
  }
  if (state.filters.isSearchingOrFiltering && searchResults != null) {
    searchGridContent(state, metrics, actions, selected, searchResults)
  } else {
    browseGridContent(state, metrics, actions, selected)
  }
}

private fun LazyGridScope.searchGridContent(
  state: LibraryState.Shown,
  metrics: TileMetrics,
  actions: LibraryActions,
  selected: Uuid?,
  searchResults: LazyPagingItems<CharacterTile>,
) {
  val isLoading = searchResults.loadState.refresh is LoadState.Loading
  val isError = searchResults.failedBeforeItsRows
  wide("search-count") {
    LibrarySearchCountBanner(
      strings = CharactersFolderCopy.searchCount,
      count = state.searchCount,
      openFolder = state.openFolder,
      openFolderHasSubFolders = state.openFolderHasSubFolders,
      isLoading = isLoading,
    )
  }
  if (isError) wide("search-error") { SearchFailedNote(actions.browse.onRetrySearch) }
  if (!isLoading && !isError && searchResults.itemCount == 0) {
    wide("search-no-match") {
      SearchNoMatchBlock(
        message = libraryNoMatchMessage(
          CharactersFolderCopy.noMatch,
          state.openFolder,
          state.filters.searchText,
          state.filters.hasFilters,
        ),
        hasFilters = state.filters.hasFilters,
        inFolder = state.openFolder != null,
        onClearFilters = actions.browse.header.onClearFilters,
        onSearchEverywhere = actions.browse.onSearchEverywhere,
      )
    }
  } else {
    items(
      count = searchResults.itemCount,
      key = { index -> searchResults.peek(index)?.id?.toString() ?: "search-$index" },
    ) { index ->
      val tile = searchResults[index]
      if (tile != null) {
        CharacterTileView(
          tile = tile,
          selected = tile.id == selected,
          metrics = metrics,
          onClick = { actions.onTile(tile.id) },
          modifier = Modifier.gridMotion(this),
          searchQuery = state.filters.searchText,
        )
      } else {
        SkeletonTile()
      }
    }
  }
  if (searchResults.failedAfterItsRows) wide("search-more-error") { SearchFailedNote(actions.browse.onRetrySearch) }
}

private fun LazyGridScope.browseGridContent(
  state: LibraryState.Shown,
  metrics: TileMetrics,
  actions: LibraryActions,
  selected: Uuid?,
) {
  state.bulk.note?.let { note ->
    wide("bulk-note") {
      BulkLibraryNoteCard(note, actions.onOpenBulkImport, actions.onDismissBulkNote)
    }
  }
  state.imports.note?.let { note ->
    wide("note") {
      ImportNoteCard(note, actions.onChooseFiles, actions.onDismissNote, importDisabled = state.otherImportRunning)
    }
  }
  if (state.importRefused) {
    wide("refused") {
      InfoBox(Res.drawable.ic_warning, Res.string.import_background_refused, liveRegion = LiveRegionMode.Polite)
    }
  }
  state.bulk.runningTile?.let { tile ->
    item(key = "bulk-running") {
      BulkRunningTileView(tile, metrics, actions.onOpenBulkImport, Modifier.gridMotion(this, fadesOut = false))
    }
  }
  items(state.imports.running, key = { "running-${it.key}" }) { file ->
    RunningTileView(file, metrics, actions.onAnswerNow, Modifier.gridMotion(this, fadesOut = false))
  }
  val folderActions = actions.browse.header.folders
  items(state.folders, key = { "folder-${it.folder.id}" }) { folderTile ->
    FolderTileView(
      folder = folderTile.folder,
      directItemCount = folderTile.directItemCount,
      directFolderCount = folderTile.directFolderCount,
      metrics = metrics,
      onOpen = { folderActions.onOpenFolder(folderTile.folder.id) },
      onRename = folderActions.onRenameFolder,
      onMove = folderActions.onMoveFolder,
      onDelete = folderActions.onDeleteFolder,
      modifier = Modifier.gridMotion(this),
    )
  }
  items(state.tiles, key = { it.id.toString() }) { tile ->
    CharacterTileView(tile, tile.id == selected, metrics, { actions.onTile(tile.id) }, Modifier.gridMotion(this))
  }
  val openFolder = state.openFolder
  val folderEmpty = openFolder != null && state.folders.isEmpty() && state.tiles.isEmpty()
  if (folderEmpty && state.imports.running.isEmpty() && state.bulk.runningTile == null) {
    wide("folder-empty") { EmptyFolderText(Res.string.folder_empty_characters, openFolder.name) }
  }
  if (state.tiles.isNotEmpty() || state.folders.isNotEmpty() || openFolder != null) {
    item(key = "create") { CreateTile(actions.onCreate, Modifier.gridMotion(this)) }
  }
}
