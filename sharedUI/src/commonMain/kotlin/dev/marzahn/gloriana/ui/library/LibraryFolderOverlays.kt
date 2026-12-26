package dev.marzahn.gloriana.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.folders.LibraryFilterController
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.folders.LibraryFolderCopy
import dev.marzahn.gloriana.ui.folders.LibraryListOverlays
import dev.marzahn.gloriana.ui.folders.LibraryOverlays
import dev.marzahn.gloriana.ui.folders.NoMatchStrings
import dev.marzahn.gloriana.ui.folders.SearchCountStrings
import dev.marzahn.gloriana.ui.folders.rememberLibraryOverlays
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_by_tags_characters_help
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_characters
import dev.marzahn.gloriana.ui.resources.folder_all_characters
import dev.marzahn.gloriana.ui.resources.folder_at_top_characters
import dev.marzahn.gloriana.ui.resources.folder_delete_characters_part
import dev.marzahn.gloriana.ui.resources.folder_empty_characters
import dev.marzahn.gloriana.ui.resources.folder_in_parent_characters
import dev.marzahn.gloriana.ui.resources.search_characters_placeholder
import dev.marzahn.gloriana.ui.resources.search_count_characters
import dev.marzahn.gloriana.ui.resources.search_count_characters_in_folder
import dev.marzahn.gloriana.ui.resources.search_count_characters_in_folder_tree
import dev.marzahn.gloriana.ui.resources.search_no_match_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_text
import dev.marzahn.gloriana.ui.resources.search_no_match_folder_text_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_text
import dev.marzahn.gloriana.ui.resources.search_no_match_text_filters
import dev.marzahn.gloriana.ui.resources.sort_characters
import dev.marzahn.gloriana.ui.state.rememberSavedUuid
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal val CharactersFolderCopy = LibraryFolderCopy(
  allLabel = Res.string.folder_all_characters,
  atTopSubtitle = Res.string.folder_at_top_characters,
  inParentSubtitle = Res.string.folder_in_parent_characters,
  deleteItemPlural = Res.plurals.folder_delete_characters_part,
  emptyFolder = Res.string.folder_empty_characters,
  tagsHelp = Res.string.filter_by_tags_characters_help,
  tagsShowResult = Res.plurals.filter_by_tags_show_characters,
  searchPlaceholder = Res.plurals.search_characters_placeholder,
  sortHeader = Res.string.sort_characters,
  searchCount = SearchCountStrings(
    all = Res.plurals.search_count_characters,
    inFolder = Res.plurals.search_count_characters_in_folder,
    inFolderTree = Res.plurals.search_count_characters_in_folder_tree,
  ),
  noMatch = NoMatchStrings(
    folderTextFilters = Res.string.search_no_match_folder_text_filters,
    folderText = Res.string.search_no_match_folder_text,
    folderFilters = Res.string.search_no_match_folder_filters,
    textFilters = Res.string.search_no_match_text_filters,
    text = Res.string.search_no_match_text,
    filters = Res.string.search_no_match_filters,
  ),
)

internal class OpenLibrarySheets(
  creating: MutableState<Boolean>,
  previewing: MutableState<Uuid?>,
  val browse: LibraryOverlays,
) {
  var creating by creating
  var previewing by previewing
    private set
  val showsCharacterSheet: Boolean get() = creating || previewing != null

  fun preview(id: Uuid) {
    previewing = id
  }

  fun closePreview() {
    previewing = null
  }
}

@Composable
internal fun rememberOpenLibrarySheets(): OpenLibrarySheets {
  val creating = rememberSaveable { mutableStateOf(false) }
  val previewing = rememberSavedUuid()
  val browse = rememberLibraryOverlays()
  return remember { OpenLibrarySheets(creating, previewing, browse) }
}

internal class CreateSheetCallbacks(
  val onDismiss: () -> Unit,
  val onImport: () -> Unit,
  val onImportFolder: () -> Unit,
  val onImportZip: () -> Unit,
  val onWrite: () -> Unit,
  val onFromJanitor: () -> Unit,
)

@Composable
internal fun CharactersLibrarySheets(
  folders: LibraryFolderController,
  filters: LibraryFilterController<CharacterSort>,
  characterTags: List<TagWithCount>,
  previewOf: (Uuid) -> Flow<PreviewRead?>,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  onAnswerBulk: (AlreadyInLibraryAnswer) -> Unit,
  shownState: LibraryState.Shown?,
  sheets: OpenLibrarySheets,
  otherImportRunning: Boolean,
  anyImportRunning: Boolean,
  deletePreviewOpen: Boolean,
  createCallbacks: CreateSheetCallbacks,
  onOpenPreview: (Uuid) -> Unit,
) {
  val browse = sheets.browse
  if (sheets.creating) {
    CreateSheet(
      onImport = createCallbacks.onImport,
      onWrite = createCallbacks.onWrite,
      onFromJanitor = createCallbacks.onFromJanitor,
      onDismiss = createCallbacks.onDismiss,
      importDisabled = otherImportRunning,
      onImportFolder = createCallbacks.onImportFolder,
      onImportZip = createCallbacks.onImportZip,
      bulkImportDisabled = anyImportRunning,
    )
  }
  sheets.previewing?.let { CharacterPreviewOverlay(it, previewOf, onOpenPreview, sheets::closePreview) }
  val tagsResultCount = shownState?.tagsResultCount ?: 0
  LibraryListOverlays(
    folders,
    filters,
    CharactersFolderCopy,
    characterTags,
    shownState?.filters,
    tagsResultCount,
    browse,
  )
  val noSheetOpen = !sheets.showsCharacterSheet && !browse.anyOpen && !deletePreviewOpen
  if (noSheetOpen && shownState != null) ImportQuestionOverlay(shownState, onAnswer, onAnswerBulk)
}

@Composable
private fun CharacterPreviewOverlay(
  id: Uuid,
  previewOf: (Uuid) -> Flow<PreviewRead?>,
  onOpenPreview: (Uuid) -> Unit,
  onDismissPreview: () -> Unit,
) {
  var enlarged by rememberSaveable { mutableStateOf(false) }
  val latestOpenPreview by rememberUpdatedState(onOpenPreview)
  val preview by remember(id) { previewOf(id) }.collectAsState(null)
  when (val read = preview) {
    null -> Unit
    PreviewRead.Unreadable -> SideEffect(id) { latestOpenPreview(id) }
    is PreviewRead.Shown -> {
      PreviewSheet(read.preview, { onOpenPreview(id) }, { enlarged = true }, onDismissPreview)
      val path = read.preview.avatarPath
      if (enlarged && path != null) FullScreenAvatar(read.preview.name, path) { enlarged = false }
    }
  }
}

@Composable
private fun ImportQuestionOverlay(
  shownState: LibraryState.Shown,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  onAnswerBulk: (AlreadyInLibraryAnswer) -> Unit,
) {
  val question = shownState.imports.question?.takeIf { it.showing }
  val bulkQuestion = shownState.bulk.question.takeIf { question == null }
  if (question != null) {
    AlreadyInLibrarySheet(question.question, onAnswer)
  } else if (bulkQuestion != null) {
    AlreadyInLibrarySheet(bulkQuestion, onAnswerBulk)
  }
}
