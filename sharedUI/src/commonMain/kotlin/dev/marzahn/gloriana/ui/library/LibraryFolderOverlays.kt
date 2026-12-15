package dev.marzahn.gloriana.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.folders.FilterByTagsPicker
import dev.marzahn.gloriana.ui.folders.FolderDialog
import dev.marzahn.gloriana.ui.folders.FolderDialogCallbacks
import dev.marzahn.gloriana.ui.folders.FolderOverlays
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_by_tags_characters_help
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_characters
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

internal class FolderOverlayCallbacks(
  val onOpenNewFromMove: (Folder) -> Unit,
  val onDismissDialog: () -> Unit,
  val onDismissTags: () -> Unit,
)

@Composable
internal fun LibraryFolderOverlays(
  folders: LibraryFolderController,
  filters: CharacterFilterController,
  characterTags: List<TagWithCount>,
  shownState: LibraryState.Shown?,
  dialog: FolderDialog?,
  tagsPickerOpen: Boolean,
  callbacks: FolderOverlayCallbacks,
) {
  FolderOverlays(
    folders = folders,
    dialog = dialog,
    callbacks = FolderDialogCallbacks(
      onOpenNewFromMoveFolder = callbacks.onOpenNewFromMove,
      onDismiss = callbacks.onDismissDialog,
    ),
  )
  if (tagsPickerOpen) {
    val filterState = shownState?.filters ?: CharacterFilterState()
    val searchCount = shownState?.searchCount ?: 0
    FilterByTagsPicker(
      tags = characterTags,
      includeIds = filterState.includeTagIds,
      excludeIds = filterState.excludeTagIds,
      helpText = stringResource(Res.string.filter_by_tags_characters_help),
      showResultLabel = pluralStringResource(Res.plurals.filter_by_tags_show_characters, searchCount, searchCount),
      onCycleTag = filters::cycleTag,
      onClear = filters::clearTagFilters,
      onDismiss = callbacks.onDismissTags,
    )
  }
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
  filters: CharacterFilterController,
  characterTags: List<TagWithCount>,
  previewOf: (Uuid) -> Flow<PreviewRead?>,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  onAnswerBulk: (AlreadyInLibraryAnswer) -> Unit,
  shownState: LibraryState.Shown?,
  creating: Boolean,
  previewing: Uuid?,
  otherImportRunning: Boolean,
  anyImportRunning: Boolean,
  folderDialog: FolderDialog?,
  tagsPickerOpen: Boolean,
  deletePreviewOpen: Boolean,
  createCallbacks: CreateSheetCallbacks,
  onOpenPreview: (Uuid) -> Unit,
  onDismissPreview: () -> Unit,
  folderCallbacks: FolderOverlayCallbacks,
) {
  if (creating) {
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
  if (previewing != null) CharacterPreviewOverlay(previewing, previewOf, onOpenPreview, onDismissPreview)
  LibraryFolderOverlays(folders, filters, characterTags, shownState, folderDialog, tagsPickerOpen, folderCallbacks)
  val noSheetOpen = !creating && previewing == null && folderDialog == null && !deletePreviewOpen && !tagsPickerOpen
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
    PreviewRead.Unreadable -> LaunchedEffect(id) { latestOpenPreview(id) }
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
