package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.folders.DeletedFolder
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderDeletePreview
import dev.marzahn.gloriana.logic.folders.FolderMoveResult
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.moveTargets
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_deleted_snack
import dev.marzahn.gloriana.ui.resources.move_to_folder_failed
import dev.marzahn.gloriana.ui.resources.move_to_folder_moved
import dev.marzahn.gloriana.ui.resources.move_to_folder_moved_top
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface FolderNameError {
  data object Empty : FolderNameError

  data class Duplicate(val name: String, val parentName: String?) : FolderNameError
}

private sealed interface DeleteOutcome {
  data class Deleted(val deleted: DeletedFolder) : DeleteOutcome

  data object Gone : DeleteOutcome

  data object Failed : DeleteOutcome
}

class LibraryFolderController(
  val kind: LibraryItemKind,
  private val folders: FolderRepository,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val openIdState = MutableStateFlow<Uuid?>(null)
  private val deletePreviewState = MutableStateFlow<FolderDeletePreview?>(null)
  private val deleteFailedState = MutableStateFlow<Folder?>(null)
  private val submission = FolderDialogSubmission(kind, folders, messages, scope)

  val openFolderId: StateFlow<Uuid?> = openIdState.asStateFlow()
  val deletePreview: StateFlow<FolderDeletePreview?> = deletePreviewState.asStateFlow()
  val deleteFailed: StateFlow<Folder?> = deleteFailedState.asStateFlow()
  val dialogError: StateFlow<FolderNameError?> = submission.error
  val dialogBusy: StateFlow<Boolean> = submission.busy

  fun moveTargets(currentFolderId: Uuid?, movingFolderId: Uuid? = null): Flow<List<FolderMoveTarget>> =
    folders.moveTargets(kind, currentFolderId, movingFolderId).fallingBackTo(emptyList())

  fun open(folderId: Uuid?) {
    openIdState.value = folderId
  }

  fun goUp(): Boolean {
    val currentId = openIdState.value ?: return false
    scope.launch {
      val parentId = failingAs(null) { folders.folder(currentId).first()?.parentId }
      if (openIdState.value == currentId) openIdState.value = parentId
    }
    return true
  }

  fun clearError() = submission.clearError()

  fun create(name: String, parentId: Uuid? = openIdState.value, onCreated: (Folder) -> Unit = {}) =
    submission.create(name, parentId, onCreated)

  fun rename(folder: Folder, name: String, onRenamed: () -> Unit = {}) = submission.rename(folder, name, onRenamed)

  fun move(folder: Folder, targetParent: Folder?) {
    scope.launch {
      val result = failingAs(null) { folders.move(folder.id, targetParent?.id) }
      messages.showMoveOutcome(folder.name, result == FolderMoveResult.Moved, targetParent?.name)
    }
  }

  fun moveItem(itemId: Uuid, itemName: String, targetFolder: Folder?) =
    submission.moveItem(itemId, itemName, targetFolder)

  fun requestDelete(folder: Folder) {
    scope.launch {
      deleteFailedState.value = null
      deletePreviewState.value = failingAs(null) { folders.deletePreview(folder.id) }
    }
  }

  fun dismissDelete() {
    deletePreviewState.value = null
  }

  fun confirmDelete() {
    val preview = deletePreviewState.value ?: return
    scope.launch {
      val folder = preview.folder
      val outcome = submission.whileBusy {
        failingAs<DeleteOutcome>(DeleteOutcome.Failed) {
          folders.delete(folder.id)?.let(DeleteOutcome::Deleted) ?: DeleteOutcome.Gone
        }
      }
      deletePreviewState.value = null
      when (outcome) {
        DeleteOutcome.Failed -> deleteFailedState.value = folder
        DeleteOutcome.Gone -> Unit
        is DeleteOutcome.Deleted -> {
          if (openIdState.value in outcome.deleted.descendantIds) {
            openIdState.value = outcome.deleted.folder.parentId
          }
          messages.show(AppMessage(getString(Res.string.folder_deleted_snack, folder.name)))
        }
      }
    }
  }
}

internal suspend fun AppMessages.showMoveOutcome(
  subjectName: String,
  moved: Boolean,
  targetName: String?,
) {
  if (!moved) {
    show(AppMessage(getString(Res.string.move_to_folder_failed, subjectName)))
    return
  }
  val text = if (targetName != null) {
    getString(Res.string.move_to_folder_moved, subjectName, targetName)
  } else {
    getString(Res.string.move_to_folder_moved_top, subjectName)
  }
  show(AppMessage(text))
}
