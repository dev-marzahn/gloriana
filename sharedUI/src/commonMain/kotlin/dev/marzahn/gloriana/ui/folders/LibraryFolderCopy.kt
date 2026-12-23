package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.search_searching
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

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
  return when {
    folder != null && query.isNotEmpty() -> stringResource(resource, folder.name, query)
    folder != null -> stringResource(resource, folder.name)
    query.isNotEmpty() -> stringResource(resource, query)
    else -> stringResource(resource)
  }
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
  FolderOverlays(folders, dialog, onDialogChange)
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
