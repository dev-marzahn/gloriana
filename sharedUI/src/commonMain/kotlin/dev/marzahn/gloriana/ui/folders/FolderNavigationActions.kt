package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.folders.Folder
import kotlin.uuid.Uuid

class FolderNavigationActions(
  val onNewFolder: () -> Unit = {},
  val onOpenFolder: (Uuid?) -> Unit = {},
  val onRenameFolder: (Folder) -> Unit = {},
  val onMoveFolder: (Folder) -> Unit = {},
  val onDeleteFolder: (Folder) -> Unit = {},
  val onRetryDeleteFolder: (Folder) -> Unit = {},
  val onGoUpFolder: () -> Unit = {},
)

internal fun folderNavigationActions(
  folders: LibraryFolderController,
  openFolder: Folder?,
  onOpenDialog: (FolderDialog) -> Unit,
) = FolderNavigationActions(
  onNewFolder = {
    folders.clearError()
    onOpenDialog(FolderDialog.New(parent = openFolder))
  },
  onOpenFolder = folders::open,
  onRenameFolder = { folder ->
    folders.clearError()
    onOpenDialog(FolderDialog.Rename(folder))
  },
  onMoveFolder = { folder -> onOpenDialog(FolderDialog.MoveFolder(folder)) },
  onDeleteFolder = folders::requestDelete,
  onRetryDeleteFolder = folders::requestDelete,
  onGoUpFolder = { folders.goUp() },
)
