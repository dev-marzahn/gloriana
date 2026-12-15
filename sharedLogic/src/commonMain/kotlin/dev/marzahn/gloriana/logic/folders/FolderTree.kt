package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

fun FolderRepository.childrenOf(kind: LibraryItemKind, parentId: Uuid?): Flow<List<Folder>> =
  folders(kind).map { list -> list.filter { it.parentId == parentId } }

fun FolderRepository.moveTargets(
  kind: LibraryItemKind,
  currentFolderId: Uuid?,
  movingFolderId: Uuid? = null,
): Flow<List<FolderMoveTarget>> = combine(folders(kind), directItemCounts(kind)) { all, counts ->
  buildMoveTargets(all, counts, currentFolderId, movingFolderId)
}

internal fun descendantIdsIn(all: List<Folder>, folderId: Uuid): Set<Uuid> {
  val byParent = all.groupBy { it.parentId }
  val visited = linkedSetOf(folderId)
  val queue = ArrayDeque(listOf(folderId))
  while (queue.isNotEmpty()) {
    val current = queue.removeFirst()
    byParent[current].orEmpty().forEach { child ->
      if (visited.add(child.id)) queue.addLast(child.id)
    }
  }
  return visited
}

internal fun hasSiblingWithName(
  allOfKind: List<Folder>,
  parentId: Uuid?,
  name: String,
  excludingId: Uuid? = null,
): Boolean = allOfKind.any { sibling ->
  sibling.parentId == parentId &&
    sibling.id != excludingId &&
    sibling.name.equals(name, ignoreCase = true)
}

private fun buildMoveTargets(
  all: List<Folder>,
  counts: Map<Uuid, Int>,
  currentFolderId: Uuid?,
  movingFolderId: Uuid?,
): List<FolderMoveTarget> {
  val moving = movingFolderId?.let { id -> all.firstOrNull { it.id == id } }
  val blockedIds = moving?.let { descendantIdsIn(all, it.id) }.orEmpty()
  val byParent = all.groupBy { it.parentId }
  val targets = mutableListOf<FolderMoveTarget>()
  targets.add(
    FolderMoveTarget(
      folder = null,
      depth = 0,
      fullPath = "",
      directItemCount = 0,
      disabled = disabledReason(null, currentFolderId, moving, blockedIds, all),
    ),
  )
  fun visit(parentId: Uuid?, depth: Int, prefix: String) {
    for (child in byParent[parentId].orEmpty()) {
      val path = if (prefix.isEmpty()) child.name else "$prefix › ${child.name}"
      targets.add(
        FolderMoveTarget(
          folder = child,
          depth = depth,
          fullPath = path,
          directItemCount = counts[child.id] ?: 0,
          disabled = disabledReason(child.id, currentFolderId, moving, blockedIds, all),
        ),
      )
      visit(child.id, depth + 1, path)
    }
  }
  visit(parentId = null, depth = 0, prefix = "")
  return targets
}

private fun disabledReason(
  targetFolderId: Uuid?,
  currentFolderId: Uuid?,
  moving: Folder?,
  blockedIds: Set<Uuid>,
  all: List<Folder>,
): MoveTargetDisabled? = when {
  targetFolderId == currentFolderId -> MoveTargetDisabled.CurrentPlace
  targetFolderId != null && targetFolderId in blockedIds -> MoveTargetDisabled.InsideMovedFolder
  moving != null && hasSiblingWithName(all, targetFolderId, moving.name, excludingId = moving.id) ->
    MoveTargetDisabled.NameConflict(moving.name)
  else -> null
}
