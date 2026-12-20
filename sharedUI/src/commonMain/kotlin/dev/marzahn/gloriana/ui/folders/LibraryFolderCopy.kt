package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.searchShortcutHint
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_detail
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_headline
import dev.marzahn.gloriana.ui.resources.search_folder_placeholder
import dev.marzahn.gloriana.ui.resources.search_searching
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val SLOW_SEARCH_MS = 300L

data class SearchCountStrings(
  val all: PluralStringResource,
  val inFolder: PluralStringResource,
  val inFolderTree: PluralStringResource,
)

private data class NoMatchKey(val inFolder: Boolean, val hasQuery: Boolean, val hasFilters: Boolean)

data class NoMatchStrings(
  val folderTextFilters: StringResource,
  val folderText: StringResource,
  val folderFilters: StringResource,
  val textFilters: StringResource,
  val text: StringResource,
  val filters: StringResource,
) {
  private val table: Map<NoMatchKey, StringResource> = mapOf(
    NoMatchKey(inFolder = true, hasQuery = true, hasFilters = true) to folderTextFilters,
    NoMatchKey(inFolder = true, hasQuery = true, hasFilters = false) to folderText,
    NoMatchKey(inFolder = true, hasQuery = false, hasFilters = true) to folderFilters,
    NoMatchKey(inFolder = true, hasQuery = false, hasFilters = false) to folderFilters,
    NoMatchKey(inFolder = false, hasQuery = true, hasFilters = true) to textFilters,
    NoMatchKey(inFolder = false, hasQuery = true, hasFilters = false) to text,
    NoMatchKey(inFolder = false, hasQuery = false, hasFilters = true) to filters,
    NoMatchKey(inFolder = false, hasQuery = false, hasFilters = false) to filters,
  )

  fun resourceFor(folder: Folder?, query: String, hasFilters: Boolean): StringResource =
    table.getValue(NoMatchKey(folder != null, query.isNotEmpty(), hasFilters))
}

data class LibraryFolderCopy(
  val allLabel: StringResource,
  val atTopSubtitle: StringResource,
  val inParentSubtitle: StringResource,
  val deleteItemPlural: PluralStringResource,
  val emptyFolder: StringResource,
  val tagsHelp: StringResource,
  val tagsShowResult: PluralStringResource,
  val searchPlaceholder: PluralStringResource,
  val sortHeader: StringResource,
  val searchCount: SearchCountStrings,
  val noMatch: NoMatchStrings,
)

class LibraryHeaderActions<Sort>(
  val onSearchChange: (String) -> Unit = {},
  val onSort: (Sort) -> Unit = {},
  val onToggleFavourites: () -> Unit = {},
  val onOpenTags: () -> Unit = {},
  val onToggleHasLorebook: (() -> Unit)? = null,
  val onClearFilters: () -> Unit = {},
  val onOpenFolder: (Uuid?) -> Unit = {},
  val onRenameFolder: (Folder) -> Unit = {},
  val onMoveFolder: (Folder) -> Unit = {},
  val onDeleteFolder: (Folder) -> Unit = {},
  val onRetryDeleteFolder: (Folder) -> Unit = {},
)

fun <Sort> LazyListScope.librarySearchAndFolderHeader(
  browse: LibraryBrowseState<Sort>,
  copy: LibraryFolderCopy,
  sortOptions: List<Pair<Sort, StringResource>>,
  density: ListDensity,
  actions: LibraryHeaderActions<Sort>,
  searchFocus: FocusRequester,
) {
  item(key = "search-field") {
    val placeholder = browse.openFolder?.let { stringResource(Res.string.search_folder_placeholder, it.name) }
      ?: pluralStringResource(copy.searchPlaceholder, browse.totalItems, browse.totalItems)
    SearchField(
      query = browse.filters.searchText,
      onQueryChange = actions.onSearchChange,
      placeholder = placeholder,
      modifier = Modifier.fillMaxWidth()
        .padding(horizontal = drawnBoxInset(density))
        .padding(bottom = GlorianaTheme.spacing.s8)
        .focusRequester(searchFocus),
      density = density, shortcutHint = searchShortcutHint(),
      onEscapeWhenEmpty = { browse.filters.hasFilters.also { if (it) actions.onClearFilters() } },
    )
  }
  item(key = "filter-row") {
    LibraryFilterRow(
      state = FilterRowState(
        sortHeader = stringResource(copy.sortHeader),
        currentSort = browse.filters.sort,
        sortOptions = sortOptions.map { (value, label) -> SortOption(value, stringResource(label)) },
        favouritesOnly = browse.filters.favouritesOnly,
        tagFilterCount = browse.filters.tagFilterCount,
        hasLorebook = browse.filters.hasLorebook,
      ),
      actions = FilterRowActions(
        onSort = actions.onSort,
        onToggleFavourites = actions.onToggleFavourites,
        onOpenTags = actions.onOpenTags,
        onToggleHasLorebook = actions.onToggleHasLorebook,
        onClearFilters = actions.onClearFilters,
      ),
      contentPadding = PaddingValues(horizontal = drawnBoxInset(density)),
      modifier = Modifier.padding(bottom = GlorianaTheme.spacing.s8),
    )
  }
  item(key = "folder-bar") {
    FolderBar(
      rootLabel = stringResource(copy.allLabel),
      path = browse.folderPath,
      density = density,
      onSelectFolder = actions.onOpenFolder,
      onRenameFolder = actions.onRenameFolder,
      onMoveFolder = actions.onMoveFolder,
      onDeleteFolder = actions.onDeleteFolder,
      modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
    )
  }
  browse.deleteFailedFolder?.let { failed ->
    item(key = "folder-delete-failed") {
      RetryNote(
        headline = stringResource(Res.string.folder_delete_failed_headline, failed.name),
        detail = Res.string.folder_delete_failed_detail,
        modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
        onRetry = { actions.onRetryDeleteFolder(failed) },
      )
    }
  }
}

@Composable
fun LibrarySearchCountBanner(
  strings: SearchCountStrings,
  count: Int,
  openFolder: Folder?,
  openFolderHasSubFolders: Boolean,
  isLoading: Boolean,
  modifier: Modifier = Modifier,
) {
  var showSlow by remember { mutableStateOf(false) }
  LaunchedEffect(isLoading) {
    if (isLoading) {
      delay(SLOW_SEARCH_MS)
      showSlow = true
    } else {
      showSlow = false
    }
  }
  val countText = if (showSlow) {
    stringResource(Res.string.search_searching)
  } else {
    searchCountLabel(strings, count, openFolder, openFolderHasSubFolders)
  }
  SearchCountLine(countText, modifier)
}

@Composable
private fun searchCountLabel(
  strings: SearchCountStrings,
  count: Int,
  openFolder: Folder?,
  openFolderHasSubFolders: Boolean,
): String {
  if (openFolder == null) return pluralStringResource(strings.all, count, count)
  val resource = if (openFolderHasSubFolders) strings.inFolderTree else strings.inFolder
  return pluralStringResource(resource, count, count, openFolder.name)
}

@Composable
fun libraryNoMatchMessage(
  strings: NoMatchStrings,
  folder: Folder?,
  searchText: String,
  hasFilters: Boolean,
): String {
  val query = searchText.trim()
  val resource = strings.resourceFor(folder, query, hasFilters)
  val args = listOfNotNull(folder?.name, query.takeIf { it.isNotEmpty() }).toTypedArray()
  return stringResource(resource, *args)
}

@Composable
fun EmptyFolderText(resource: StringResource, folderName: String, modifier: Modifier = Modifier) {
  Text(
    text = stringResource(resource, folderName),
    modifier = modifier.fillMaxWidth().padding(vertical = GlorianaTheme.spacing.s24),
    style = GlorianaTheme.type.material.bodyMedium,
    color = GlorianaTheme.colors.textMuted,
    textAlign = TextAlign.Center,
  )
}

fun Modifier.libraryListKeys(
  inFolder: Boolean,
  searchFocus: FocusRequester,
  onGoUp: () -> Unit,
): Modifier = onKeyEvent { event ->
  if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
  when (event.key) {
    Key.Slash -> true.also { searchFocus.requestFocus() }
    Key.Backspace -> inFolder.also { if (it) onGoUp() }
    else -> false
  }
}

@Composable
fun <Sort> LibraryListOverlays(
  folders: LibraryFolderController,
  filters: LibraryFilterController<Sort>,
  copy: LibraryFolderCopy,
  tags: List<TagWithCount>,
  browse: LibraryBrowseState<Sort>,
  tagsResultCount: Int,
  dialog: FolderDialog?,
  tagsPickerOpen: Boolean,
  onDialogChange: (FolderDialog?) -> Unit,
  onDismissTags: () -> Unit,
) {
  FolderOverlays(
    folders = folders,
    dialog = dialog,
    callbacks = FolderDialogCallbacks(
      onOpenNewFromMoveFolder = { folder ->
        folders.clearError()
        onDialogChange(FolderDialog.New(parent = null, thenMoveFolder = folder))
      },
      onOpenNewFromMoveItem = { item ->
        folders.clearError()
        onDialogChange(FolderDialog.New(parent = null, thenMoveItem = item))
      },
      onDismiss = { onDialogChange(null) },
    ),
  )
  if (tagsPickerOpen) {
    FilterByTagsPicker(
      tags = tags,
      includeIds = browse.filters.includeTagIds,
      excludeIds = browse.filters.excludeTagIds,
      helpText = stringResource(copy.tagsHelp),
      showResultLabel = pluralStringResource(copy.tagsShowResult, tagsResultCount, tagsResultCount),
      onCycleTag = filters::cycleTag,
      onClear = filters::clearTagFilters,
      onDismiss = onDismissTags,
    )
  }
}
