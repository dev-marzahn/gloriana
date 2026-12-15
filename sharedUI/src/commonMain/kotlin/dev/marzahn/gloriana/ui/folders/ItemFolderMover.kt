package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.ItemFolderResult
import dev.marzahn.gloriana.logic.folders.moveTargets
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_create_failed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

class ItemFolderMover(
  val kind: LibraryItemKind,
  private val folders: FolderRepository,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val errorState = MutableStateFlow<FolderNameError?>(null)
  private val busyState = MutableStateFlow(false)

  val dialogError: StateFlow<FolderNameError?> = errorState.asStateFlow()
  val dialogBusy: StateFlow<Boolean> = busyState.asStateFlow()

  fun moveTargets(currentFolderId: Uuid?): Flow<List<FolderMoveTarget>> =
    folders.moveTargets(kind, currentFolderId).catch { emit(emptyList()) }

  fun clearError() {
    errorState.value = null
  }

  fun moveItem(itemId: Uuid, itemName: String, targetFolder: Folder?) {
    scope.launch {
      val result = failingAs(null) { folders.moveItem(kind, itemId, targetFolder?.id) }
      messages.showMoveOutcome(itemName, result == ItemFolderResult.Moved, targetFolder?.name)
    }
  }

  fun createAndMoveItem(itemId: Uuid, itemName: String, folderName: String, onDone: () -> Unit) {
    scope.launch {
      busyState.value = true
      val trimmed = folderName.trim()
      val result = failingAs(null) { folders.create(kind, trimmed, parentId = null) }
      busyState.value = false
      when (result) {
        is FolderCreateResult.Created -> {
          errorState.value = null
          onDone()
          moveItem(itemId, itemName, result.folder)
        }
        FolderCreateResult.EmptyName -> errorState.value = FolderNameError.Empty
        FolderCreateResult.DuplicateName -> errorState.value = FolderNameError.Duplicate(trimmed, parentName = null)
        FolderCreateResult.ParentGone, FolderCreateResult.WrongKind, null ->
          messages.show(AppMessage(getString(Res.string.folder_create_failed, trimmed)))
      }
    }
  }
}
