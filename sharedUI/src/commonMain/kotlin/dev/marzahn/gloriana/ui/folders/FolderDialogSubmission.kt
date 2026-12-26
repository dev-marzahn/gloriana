package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRenameResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.ItemFolderResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_create_failed
import dev.marzahn.gloriana.ui.resources.folder_rename_failed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal class FolderDialogSubmission(
  private val kind: LibraryItemKind,
  private val folders: FolderRepository,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val errorState = MutableStateFlow<FolderNameError?>(null)
  private val busyState = MutableStateFlow(false)

  val error: StateFlow<FolderNameError?> = errorState.asStateFlow()
  val busy: StateFlow<Boolean> = busyState.asStateFlow()

  fun clearError() {
    errorState.value = null
  }

  fun create(name: String, parentId: Uuid?, onCreated: (Folder) -> Unit) {
    scope.launch { createFolder(name, parentId)?.let(onCreated) }
  }

  fun rename(folder: Folder, name: String, onDone: () -> Unit) {
    scope.launch {
      val trimmed = name.trim()
      when (whileBusy { failingAs(null) { folders.rename(folder.id, trimmed) } }) {
        is FolderRenameResult.Renamed -> {
          clearError()
          onDone()
        }
        FolderRenameResult.EmptyName -> errorState.value = FolderNameError.Empty
        FolderRenameResult.DuplicateName -> showDuplicate(trimmed, folder.parentId)
        FolderRenameResult.Gone, null -> {
          messages.show(AppMessage(getString(Res.string.folder_rename_failed, folder.name)))
          onDone()
        }
      }
    }
  }

  fun moveItem(itemId: Uuid, itemName: String, targetFolder: Folder?) {
    scope.launch { moveItemAndReport(itemId, itemName, targetFolder) }
  }

  fun createAndMoveItem(itemId: Uuid, itemName: String, folderName: String, onCreated: () -> Unit) {
    scope.launch {
      val created = createFolder(folderName, parentId = null) ?: return@launch
      onCreated()
      moveItemAndReport(itemId, itemName, created)
    }
  }

  suspend fun <T> whileBusy(work: suspend () -> T): T {
    busyState.value = true
    return try {
      work()
    } finally {
      busyState.value = false
    }
  }

  private suspend fun createFolder(name: String, parentId: Uuid?): Folder? {
    val trimmed = name.trim()
    when (val result = whileBusy { failingAs(null) { folders.create(kind, trimmed, parentId) } }) {
      is FolderCreateResult.Created -> {
        clearError()
        return result.folder
      }
      FolderCreateResult.EmptyName -> errorState.value = FolderNameError.Empty
      FolderCreateResult.DuplicateName -> showDuplicate(trimmed, parentId)
      FolderCreateResult.ParentGone, FolderCreateResult.WrongKind, null ->
        messages.show(AppMessage(getString(Res.string.folder_create_failed, trimmed)))
    }
    return null
  }

  private suspend fun showDuplicate(name: String, parentId: Uuid?) {
    val parentName = parentId?.let { id -> failingAs(null) { folders.folder(id).first()?.name } }
    errorState.value = FolderNameError.Duplicate(name, parentName)
  }

  private suspend fun moveItemAndReport(itemId: Uuid, itemName: String, targetFolder: Folder?) {
    val result = failingAs(null) { folders.moveItem(kind, itemId, targetFolder?.id) }
    messages.showMoveOutcome(itemName, result == ItemFolderResult.Moved, targetFolder?.name)
  }
}
