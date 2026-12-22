package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.lists.listContentGutter
import dev.marzahn.gloriana.ui.lists.topLevelListInset
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_detail
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_headline
import dev.marzahn.gloriana.ui.resources.search_folder_placeholder
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val LIST_HEADER_KEY = "list-header"

class LibraryHeaderActions<Sort>(
  val onSearchChange: (String) -> Unit = {},
  val onSort: (Sort) -> Unit = {},
  val onToggleFavourites: () -> Unit = {},
  val onOpenTags: () -> Unit = {},
  val onToggleHasLorebook: (() -> Unit)? = null,
  val onClearFilters: () -> Unit = {},
  val folders: FolderNavigationActions = FolderNavigationActions(),
)

class FolderBarState(
  val rootLabel: StringResource,
  val path: List<Folder>,
  val deleteFailedFolder: Folder?,
)

class LibrarySearchState<Sort>(
  val filters: LibraryFilterState<Sort>,
  val totalItems: Int,
  val copy: LibraryFolderCopy,
  val sortOptions: List<Pair<Sort, StringResource>>,
)

internal fun LazyListScope.listHeader(density: ListDensity, parts: @Composable ColumnScope.(gutter: Dp) -> Unit) {
  item(key = LIST_HEADER_KEY) {
    ListHeader(
      gutter = listContentGutter(density == ListDensity.Pane),
      listMargin = topLevelListInset,
      modifier = Modifier.padding(bottom = GlorianaTheme.spacing.s8),
      parts = parts,
    )
  }
}

internal fun LazyGridScope.gridHeader(density: ListDensity, parts: @Composable ColumnScope.(gutter: Dp) -> Unit) {
  item(key = LIST_HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) {
    val gutter = listContentGutter(density == ListDensity.Pane)
    ListHeader(gutter = gutter, listMargin = gutter, parts = parts)
  }
}

@Composable
private fun ListHeader(
  gutter: Dp,
  listMargin: Dp,
  modifier: Modifier = Modifier,
  parts: @Composable ColumnScope.(gutter: Dp) -> Unit,
) {
  Column(
    modifier.reachingPastSides(listMargin).fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    parts(gutter)
  }
}

private fun Modifier.reachingPastSides(margin: Dp): Modifier = layout { measurable, constraints ->
  val reach = margin.roundToPx()
  val placeable = measurable.measure(constraints.offset(horizontal = 2 * reach))
  layout(placeable.width - 2 * reach, placeable.height) { placeable.place(-reach, 0) }
}

@Composable
internal fun <Sort> ColumnScope.LibraryHeaderParts(
  search: LibrarySearchState<Sort>,
  folderBar: FolderBarState,
  density: ListDensity,
  gutter: Dp,
  actions: LibraryHeaderActions<Sort>,
  searchFocus: FocusRequester,
) {
  val filters = search.filters
  SearchField(
    query = filters.searchText,
    onQueryChange = actions.onSearchChange,
    placeholder = folderBar.path.lastOrNull()?.let { stringResource(Res.string.search_folder_placeholder, it.name) }
      ?: pluralStringResource(search.copy.searchPlaceholder, search.totalItems, search.totalItems),
    modifier = Modifier.fillMaxWidth().padding(horizontal = gutter).focusRequester(searchFocus),
    density = density,
    onEscapeWhenEmpty = { filters.hasFilters.also { if (it) actions.onClearFilters() } },
  )
  LibraryFilterRow(
    state = FilterRowState(
      sortHeader = stringResource(search.copy.sortHeader),
      currentSort = filters.sort,
      sortOptions = search.sortOptions.map { (value, label) -> SortOption(value, stringResource(label)) },
      favouritesOnly = filters.favouritesOnly,
      tagFilterCount = filters.tagFilterCount,
      hasLorebook = filters.hasLorebook,
    ),
    actions = FilterRowActions(
      onSort = actions.onSort,
      onToggleFavourites = actions.onToggleFavourites,
      onOpenTags = actions.onOpenTags,
      onToggleHasLorebook = actions.onToggleHasLorebook,
      onClearFilters = actions.onClearFilters,
    ),
    contentPadding = PaddingValues(horizontal = gutter),
  )
  FolderBarParts(folderBar, density, gutter, actions.folders)
}

@Composable
internal fun ColumnScope.FolderBarParts(
  state: FolderBarState,
  density: ListDensity,
  gutter: Dp,
  actions: FolderNavigationActions,
) {
  FolderBar(
    rootLabel = stringResource(state.rootLabel),
    path = state.path,
    density = density,
    onSelectFolder = actions.onOpenFolder,
    onRenameFolder = actions.onRenameFolder,
    onMoveFolder = actions.onMoveFolder,
    onDeleteFolder = actions.onDeleteFolder,
    modifier = Modifier.padding(horizontal = gutter),
  )
  state.deleteFailedFolder?.let { failed ->
    RetryNote(
      headline = stringResource(Res.string.folder_delete_failed_headline, failed.name),
      detail = Res.string.folder_delete_failed_detail,
      modifier = Modifier.padding(horizontal = gutter),
      onRetry = { actions.onRetryDeleteFolder(failed) },
    )
  }
}
