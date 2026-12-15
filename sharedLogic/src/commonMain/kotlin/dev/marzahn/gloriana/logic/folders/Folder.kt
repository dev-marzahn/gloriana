package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlin.uuid.Uuid

data class Folder(
  val id: Uuid,
  val kind: LibraryItemKind,
  val name: String,
  val parentId: Uuid?,
)

data class FolderRenamePlan(
  val folderId: Uuid,
  val fromName: String,
  val toName: String,
)

data class FolderDeletePreview(
  val folder: Folder,
  val parentName: String?,
  val directItemCount: Int,
  val directFolderCount: Int,
  val renames: List<FolderRenamePlan>,
)

data class DeletedFolder(
  val folder: Folder,
  val descendantIds: Set<Uuid>,
)

sealed interface MoveTargetDisabled {
  data object CurrentPlace : MoveTargetDisabled

  data object InsideMovedFolder : MoveTargetDisabled

  data class NameConflict(val folderName: String) : MoveTargetDisabled
}

data class FolderMoveTarget(
  val folder: Folder?,
  val depth: Int,
  val fullPath: String,
  val directItemCount: Int,
  val disabled: MoveTargetDisabled?,
)

sealed interface FolderCreateResult {
  data class Created(val folder: Folder) : FolderCreateResult

  data object EmptyName : FolderCreateResult

  data object DuplicateName : FolderCreateResult

  data object ParentGone : FolderCreateResult

  data object WrongKind : FolderCreateResult
}

sealed interface FolderRenameResult {
  data class Renamed(val folder: Folder) : FolderRenameResult

  data object EmptyName : FolderRenameResult

  data object DuplicateName : FolderRenameResult

  data object Gone : FolderRenameResult
}

sealed interface FolderMoveResult {
  data object Moved : FolderMoveResult

  data object Gone : FolderMoveResult

  data object ParentGone : FolderMoveResult

  data object WrongKind : FolderMoveResult

  data object Cycle : FolderMoveResult

  data object DuplicateName : FolderMoveResult
}

sealed interface ItemFolderResult {
  data object Moved : ItemFolderResult

  data object ItemGone : ItemFolderResult

  data object FolderGone : ItemFolderResult

  data object WrongKind : ItemFolderResult
}
