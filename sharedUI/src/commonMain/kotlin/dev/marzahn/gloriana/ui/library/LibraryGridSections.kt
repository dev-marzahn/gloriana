package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.folders.FilterRowActions
import dev.marzahn.gloriana.ui.folders.FilterRowState
import dev.marzahn.gloriana.ui.folders.FolderBar
import dev.marzahn.gloriana.ui.folders.LibraryFilterRow
import dev.marzahn.gloriana.ui.folders.SearchCountLine
import dev.marzahn.gloriana.ui.folders.SearchFailedNote
import dev.marzahn.gloriana.ui.folders.SearchNoMatchBlock
import dev.marzahn.gloriana.ui.folders.SortOption
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_all_characters
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_detail
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_headline
import dev.marzahn.gloriana.ui.resources.folder_empty_characters
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.import_background_refused
import dev.marzahn.gloriana.ui.resources.search_characters_placeholder
import dev.marzahn.gloriana.ui.resources.search_count_characters
import dev.marzahn.gloriana.ui.resources.search_count_characters_in_folder
import dev.marzahn.gloriana.ui.resources.search_count_characters_in_folder_tree
import dev.marzahn.gloriana.ui.resources.search_folder_placeholder
import dev.marzahn.gloriana.ui.resources.search_no_match_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_text
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_text_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_text
import dev.marzahn.gloriana.ui.resources.search_no_match_text_filters
import dev.marzahn.gloriana.ui.resources.search_searching
import dev.marzahn.gloriana.ui.resources.sort_characters
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val SLOW_SEARCH_MS = 300L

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
  searchAndFilterHeader(state, density, actions, searchFocus)
  state.deleteFailedFolder?.let { failed ->
    wide("folder-delete-failed") {
      RetryNote(
        headline = stringResource(Res.string.folder_delete_failed_headline, failed.name),
        detail = Res.string.folder_delete_failed_detail,
        onRetry = { actions.onRetryDeleteFolder(failed) },
      )
    }
  }
  if (state.filters.isSearchingOrFiltering && searchResults != null) {
    searchGridContent(state, metrics, actions, selected, searchResults)
  } else {
    browseGridContent(state, metrics, actions, selected)
  }
}

private fun LazyGridScope.searchAndFilterHeader(
  state: LibraryState.Shown,
  density: ListDensity,
  actions: LibraryActions,
  searchFocus: FocusRequester,
) {
  wide("search-field") {
    val placeholder = state.openFolder?.let { stringResource(Res.string.search_folder_placeholder, it.name) }
      ?: stringResource(Res.string.search_characters_placeholder, state.totalCharacters)
    SearchField(
      query = state.filters.searchText,
      onQueryChange = actions.onSearchChange,
      placeholder = placeholder,
      modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
      density = density,
      onEscapeWhenEmpty = { state.filters.hasFilters.also { if (it) actions.onClearFilters() } },
    )
  }
  wide("filter-row") {
    LibraryFilterRow(
      state = FilterRowState(
        sortHeader = stringResource(Res.string.sort_characters),
        currentSort = state.filters.sort,
        sortOptions = listOf(
          SortOption(CharacterSort.NewestFirst, stringResource(Res.string.sort_newest_first)),
          SortOption(CharacterSort.Name, stringResource(Res.string.sort_name)),
          SortOption(CharacterSort.LastChatted, stringResource(Res.string.sort_last_chatted)),
        ),
        favouritesOnly = state.filters.favouritesOnly,
        tagFilterCount = state.filters.tagFilterCount,
        hasLorebook = state.filters.hasLorebook,
      ),
      actions = FilterRowActions(
        onSort = actions.onSort,
        onToggleFavourites = actions.onToggleFavourites,
        onOpenTags = actions.onOpenTags,
        onToggleHasLorebook = actions.onToggleHasLorebook,
        onClearFilters = actions.onClearFilters,
      ),
      contentPadding = PaddingValues(0.dp),
    )
  }
  wide("folder-bar") {
    FolderBar(
      rootLabel = stringResource(Res.string.folder_all_characters),
      path = state.folderPath,
      density = density,
      onSelectFolder = actions.onOpenFolder,
      onRenameFolder = actions.onRenameFolder,
      onMoveFolder = actions.onMoveFolder,
      onDeleteFolder = actions.onDeleteFolder,
    )
  }
}

private fun LazyGridScope.searchGridContent(
  state: LibraryState.Shown,
  metrics: TileMetrics,
  actions: LibraryActions,
  selected: Uuid?,
  searchResults: LazyPagingItems<CharacterTile>,
) {
  val refreshState = searchResults.loadState.refresh
  val isLoading = refreshState is LoadState.Loading
  val isError = refreshState is LoadState.Error
  wide("search-count") { SearchCountBanner(state, isLoading) }
  if (isError) wide("search-error") { SearchFailedNote(onRetry = searchResults::retry) }
  if (!isLoading && !isError && searchResults.itemCount == 0) {
    wide("search-no-match") {
      SearchNoMatchBlock(
        message = noMatchMessage(state),
        hasFilters = state.filters.hasFilters,
        inFolder = state.openFolder != null,
        onClearFilters = actions.onClearFilters,
        onSearchEverywhere = actions.onSearchEverywhere,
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
          modifier = Modifier.animateItem(),
          searchQuery = state.filters.searchText,
        )
      } else {
        SkeletonTile()
      }
    }
  }
}

@Composable
private fun SearchCountBanner(state: LibraryState.Shown, isLoading: Boolean) {
  var showSlow by remember { mutableStateOf(false) }
  LaunchedEffect(isLoading) {
    if (isLoading) {
      delay(SLOW_SEARCH_MS)
      showSlow = true
    } else {
      showSlow = false
    }
  }
  val openFolder = state.openFolder
  val countText = when {
    showSlow -> stringResource(Res.string.search_searching)
    openFolder != null && state.openFolderHasSubFolders -> pluralStringResource(
      Res.plurals.search_count_characters_in_folder_tree,
      state.searchCount,
      state.searchCount,
      openFolder.name,
    )
    openFolder != null -> pluralStringResource(
      Res.plurals.search_count_characters_in_folder,
      state.searchCount,
      state.searchCount,
      openFolder.name,
    )
    else -> pluralStringResource(Res.plurals.search_count_characters, state.searchCount, state.searchCount)
  }
  SearchCountLine(countText)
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
      BulkRunningTileView(tile, metrics, actions.onOpenBulkImport, Modifier.animateItem(fadeOutSpec = null))
    }
  }
  items(state.imports.running, key = { "running-${it.key}" }) { file ->
    RunningTileView(file, metrics, actions.onAnswerNow, Modifier.animateItem(fadeOutSpec = null))
  }
  items(state.folders, key = { "folder-${it.folder.id}" }) { folderTile ->
    FolderTileView(
      folder = folderTile.folder,
      directItemCount = folderTile.directItemCount,
      directFolderCount = folderTile.directFolderCount,
      metrics = metrics,
      onOpen = { actions.onOpenFolder(folderTile.folder.id) },
      onRename = actions.onRenameFolder,
      onMove = actions.onMoveFolder,
      onDelete = actions.onDeleteFolder,
      modifier = Modifier.animateItem(),
    )
  }
  items(state.tiles, key = { it.id.toString() }) { tile ->
    CharacterTileView(tile, tile.id == selected, metrics, { actions.onTile(tile.id) }, Modifier.animateItem())
  }
  val openFolder = state.openFolder
  val folderEmpty = openFolder != null && state.folders.isEmpty() && state.tiles.isEmpty()
  if (folderEmpty && state.imports.running.isEmpty() && state.bulk.runningTile == null) {
    wide("folder-empty") {
      Text(
        text = stringResource(Res.string.folder_empty_characters, openFolder.name),
        modifier = Modifier.fillMaxWidth().padding(vertical = GlorianaTheme.spacing.s24),
        style = GlorianaTheme.type.material.bodyMedium,
        color = GlorianaTheme.colors.textMuted,
        textAlign = TextAlign.Center,
      )
    }
  }
  if (state.tiles.isNotEmpty() || state.folders.isNotEmpty() || openFolder != null) {
    item(key = "create") { CreateTile(actions.onCreate, Modifier.animateItem()) }
  }
}

@Composable
private fun noMatchMessage(state: LibraryState.Shown): String {
  val query = state.filters.searchText.trim()
  val hasFilters = state.filters.hasFilters
  val folder = state.openFolder
  return when {
    folder != null && query.isNotEmpty() && hasFilters ->
      stringResource(Res.string.search_no_match_folder_text_filters, folder.name, query)
    folder != null && query.isNotEmpty() ->
      stringResource(Res.string.search_no_match_folder_text, folder.name, query)
    folder != null ->
      stringResource(Res.string.search_no_match_folder_filters, folder.name)
    query.isNotEmpty() && hasFilters ->
      stringResource(Res.string.search_no_match_text_filters, query)
    query.isNotEmpty() ->
      stringResource(Res.string.search_no_match_text, query)
    else ->
      stringResource(Res.string.search_no_match_filters)
  }
}
