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
import dev.marzahn.gloriana.ui.folders.DeleteFolderConfirmation
import dev.marzahn.gloriana.ui.folders.FilterByTagsPicker
import dev.marzahn.gloriana.ui.folders.FolderNameError
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.folders.MoveToFolderPicker
import dev.marzahn.gloriana.ui.folders.NewFolderSheet
import dev.marzahn.gloriana.ui.folders.RenameFolderSheet
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_by_tags_characters_help
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_characters
import dev.marzahn.gloriana.ui.resources.folder_all_characters
import dev.marzahn.gloriana.ui.resources.folder_at_top_characters
import dev.marzahn.gloriana.ui.resources.folder_delete_characters_part
import dev.marzahn.gloriana.ui.resources.folder_in_parent_characters
import dev.marzahn.gloriana.ui.resources.folder_name_duplicate
import dev.marzahn.gloriana.ui.resources.folder_name_duplicate_top
import dev.marzahn.gloriana.ui.resources.folder_name_empty
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

internal sealed interface FolderDialog {
  data class New(val parent: Folder?, val thenMoveFolder: Folder? = null) : FolderDialog

  data class Rename(val folder: Folder) : FolderDialog

  data class Move(val folder: Folder) : FolderDialog
}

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
  val deletePreview by folders.deletePreview.collectAsStateWithLifecycle()
  val folderBusy by folders.dialogBusy.collectAsStateWithLifecycle()
  if (dialog != null) {
    FolderDialogOverlay(folders, dialog, folderBusy, callbacks)
  }
  if (deletePreview != null) {
    DeleteFolderConfirmation(
      preview = checkNotNull(deletePreview),
      itemPlural = Res.plurals.folder_delete_characters_part,
      onConfirm = folders::confirmDelete,
      onDismiss = folders::dismissDelete,
      busy = folderBusy,
    )
  }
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

@Composable
private fun FolderDialogOverlay(
  folders: LibraryFolderController,
  dialog: FolderDialog,
  busy: Boolean,
  callbacks: FolderOverlayCallbacks,
) {
  val folderError by folders.dialogError.collectAsStateWithLifecycle()
  val errorText = folderErrorText(folderError)
  val dismiss = {
    folders.clearError()
    callbacks.onDismissDialog()
  }
  when (dialog) {
    is FolderDialog.New -> {
      val subtitle = dialog.parent?.let { stringResource(Res.string.folder_in_parent_characters, it.name) }
        ?: stringResource(Res.string.folder_at_top_characters)
      NewFolderSheet(
        subtitle = subtitle,
        error = errorText,
        busy = busy,
        onNameChange = folders::clearError,
        onCreate = { name ->
          folders.create(name, dialog.parent?.id) { created ->
            callbacks.onDismissDialog()
            dialog.thenMoveFolder?.let { toMove -> folders.move(toMove, created) }
          }
        },
        onDismiss = dismiss,
      )
    }
    is FolderDialog.Rename -> RenameFolderSheet(
      currentName = dialog.folder.name,
      error = errorText,
      busy = busy,
      onNameChange = folders::clearError,
      onRename = { name -> folders.rename(dialog.folder, name) { callbacks.onDismissDialog() } },
      onDismiss = dismiss,
    )
    is FolderDialog.Move -> {
      val targets by remember(dialog.folder.id, dialog.folder.parentId) {
        folders.moveTargets(dialog.folder.parentId, dialog.folder.id)
      }.collectAsStateWithLifecycle(emptyList())
      MoveToFolderPicker(
        subjectName = dialog.folder.name,
        rootLabel = stringResource(Res.string.folder_all_characters),
        targets = targets,
        onPickFolder = { target ->
          callbacks.onDismissDialog()
          folders.move(dialog.folder, target.folder)
        },
        onNewFolder = { callbacks.onOpenNewFromMove(dialog.folder) },
        onDismiss = callbacks.onDismissDialog,
      )
    }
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

@Composable
internal fun folderErrorText(error: FolderNameError?): String? = when (error) {
  null -> null
  FolderNameError.Empty -> stringResource(Res.string.folder_name_empty)
  is FolderNameError.Duplicate -> if (error.parentName != null) {
    stringResource(Res.string.folder_name_duplicate, error.parentName, error.name)
  } else {
    stringResource(Res.string.folder_name_duplicate_top, error.name)
  }
}
