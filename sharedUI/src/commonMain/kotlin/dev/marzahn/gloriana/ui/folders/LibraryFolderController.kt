package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.folders.DeletedFolder
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderDeletePreview
import dev.marzahn.gloriana.logic.folders.FolderMoveResult
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.FolderRenameResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.ItemFolderResult
import dev.marzahn.gloriana.logic.folders.moveTargets
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_create_failed
import dev.marzahn.gloriana.ui.resources.folder_deleted_snack
import dev.marzahn.gloriana.ui.resources.folder_rename_failed
import dev.marzahn.gloriana.ui.resources.move_to_folder_failed
import dev.marzahn.gloriana.ui.resources.move_to_folder_moved
import dev.marzahn.gloriana.ui.resources.move_to_folder_moved_top
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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
  private val kind: LibraryItemKind,
  private val folders: FolderRepository,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val openIdState = MutableStateFlow<Uuid?>(null)
  private val deletePreviewState = MutableStateFlow<FolderDeletePreview?>(null)
  private val deleteFailedState = MutableStateFlow<Folder?>(null)
  private val errorState = MutableStateFlow<FolderNameError?>(null)
  private val busyState = MutableStateFlow(false)

  val openFolderId: StateFlow<Uuid?> = openIdState.asStateFlow()
  val deletePreview: StateFlow<FolderDeletePreview?> = deletePreviewState.asStateFlow()
  val deleteFailed: StateFlow<Folder?> = deleteFailedState.asStateFlow()
  val dialogError: StateFlow<FolderNameError?> = errorState.asStateFlow()
  val dialogBusy: StateFlow<Boolean> = busyState.asStateFlow()

  fun moveTargets(currentFolderId: Uuid?, movingFolderId: Uuid? = null): Flow<List<FolderMoveTarget>> =
    folders.moveTargets(kind, currentFolderId, movingFolderId).catch { emit(emptyList()) }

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

  fun clearError() {
    errorState.value = null
  }

  fun create(name: String, parentId: Uuid? = openIdState.value, onCreated: (Folder) -> Unit = {}) {
    scope.launch {
      busyState.value = true
      val trimmed = name.trim()
      val result = failingAs(null) { folders.create(kind, trimmed, parentId) }
      busyState.value = false
      when (result) {
        is FolderCreateResult.Created -> {
          errorState.value = null
          onCreated(result.folder)
        }
        FolderCreateResult.EmptyName -> errorState.value = FolderNameError.Empty
        FolderCreateResult.DuplicateName -> {
          val parentName = parentId?.let { id -> failingAs(null) { folders.folder(id).first()?.name } }
          errorState.value = FolderNameError.Duplicate(trimmed, parentName)
        }
        FolderCreateResult.ParentGone, FolderCreateResult.WrongKind, null ->
          messages.show(AppMessage(getString(Res.string.folder_create_failed, trimmed)))
      }
    }
  }

  fun rename(folder: Folder, name: String, onRenamed: () -> Unit = {}) {
    scope.launch {
      busyState.value = true
      val trimmed = name.trim()
      val result = failingAs(null) { folders.rename(folder.id, trimmed) }
      busyState.value = false
      when (result) {
        is FolderRenameResult.Renamed -> {
          errorState.value = null
          onRenamed()
        }
        FolderRenameResult.EmptyName -> errorState.value = FolderNameError.Empty
        FolderRenameResult.DuplicateName -> {
          val parentName = folder.parentId?.let { id -> failingAs(null) { folders.folder(id).first()?.name } }
          errorState.value = FolderNameError.Duplicate(trimmed, parentName)
        }
        FolderRenameResult.Gone, null -> {
          messages.show(AppMessage(getString(Res.string.folder_rename_failed, folder.name)))
          onRenamed()
        }
      }
    }
  }

  fun move(folder: Folder, targetParent: Folder?) {
    scope.launch {
      val result = failingAs(null) { folders.move(folder.id, targetParent?.id) }
      messages.showMoveOutcome(folder.name, result == FolderMoveResult.Moved, targetParent?.name)
    }
  }

  fun moveItem(itemId: Uuid, itemName: String, targetFolder: Folder?) {
    scope.launch {
      val result = failingAs(null) { folders.moveItem(kind, itemId, targetFolder?.id) }
      messages.showMoveOutcome(itemName, result == ItemFolderResult.Moved, targetFolder?.name)
    }
  }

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
      busyState.value = true
      val folder = preview.folder
      val outcome = failingAs<DeleteOutcome>(DeleteOutcome.Failed) {
        folders.delete(folder.id)?.let(DeleteOutcome::Deleted) ?: DeleteOutcome.Gone
      }
      busyState.value = false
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

fun LibraryFolderController.createAndMoveItem(
  itemId: Uuid,
  itemName: String,
  folderName: String,
  onDone: () -> Unit,
) {
  create(folderName, parentId = null) { created ->
    onDone()
    moveItem(itemId, itemName, created)
  }
}

private suspend fun AppMessages.showMoveOutcome(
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
