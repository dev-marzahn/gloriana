package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderMoveTarget
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.folders.moveTargets
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

class ItemFolderMover(
  val kind: LibraryItemKind,
  private val folders: FolderRepository,
  messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val submission = FolderDialogSubmission(kind, folders, messages, scope)

  val dialogError: StateFlow<FolderNameError?> = submission.error
  val dialogBusy: StateFlow<Boolean> = submission.busy

  fun currentFolderOf(storedItem: Flow<Uuid?>): StateFlow<Uuid?> = storedItem
    .readOfStoredItem(whenNotStored = null, ::folderOf)
    .stateIn(scope, WhileCollected, null)

  fun folderOf(itemId: Uuid): Flow<Uuid?> = folders.folderOf(kind, itemId)

  fun folderName(folderId: Uuid): Flow<String?> = folders.folder(folderId).map { it?.name }

  fun moveTargets(currentFolderId: Uuid?): Flow<List<FolderMoveTarget>> =
    folders.moveTargets(kind, currentFolderId).fallingBackTo(emptyList())

  fun clearError() = submission.clearError()

  fun moveItem(itemId: Uuid, itemName: String, targetFolder: Folder?) =
    submission.moveItem(itemId, itemName, targetFolder)

  fun createAndMoveItem(itemId: Uuid, itemName: String, folderName: String, onDone: () -> Unit) =
    submission.createAndMoveItem(itemId, itemName, folderName, onDone)
}
