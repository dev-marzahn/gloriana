package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.folders.storage.FolderDao
import dev.marzahn.gloriana.logic.folders.storage.FolderEntity
import dev.marzahn.gloriana.logic.folders.storage.FoldersEntityType
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.LibraryItemTables
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class FolderRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: FolderDao,
  private val items: LibraryItemTables,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  fun folders(kind: LibraryItemKind): Flow<List<Folder>> =
    dao.observeAll(kind).map { rows -> rows.map { it.toFolder() } }

  fun folder(id: Uuid): Flow<Folder?> = dao.observe(id).map { it?.toFolder() }

  fun childrenOf(kind: LibraryItemKind, parentId: Uuid?): Flow<List<Folder>> =
    (if (parentId == null) dao.observeRoots(kind) else dao.observeChildren(kind, parentId))
      .map { rows -> rows.map { it.toFolder() } }

  fun folderOf(kind: LibraryItemKind, itemId: Uuid): Flow<Uuid?> = items.table(kind).observeFolder(itemId)

  suspend fun descendantIdsOf(kind: LibraryItemKind, folderId: Uuid): Set<Uuid> = database.readTransaction {
    val root = dao.find(folderId)
    if (root == null || root.itemKind != kind) return@readTransaction emptySet()
    val byParent = dao.allOfKind(kind).groupBy { it.parentId }
    val visited = linkedSetOf(folderId)
    val queue = ArrayDeque(listOf(folderId))
    while (queue.isNotEmpty()) {
      val current = queue.removeFirst()
      byParent[current].orEmpty().forEach { child ->
        if (visited.add(child.id)) queue.addLast(child.id)
      }
    }
    visited
  }

  suspend fun create(kind: LibraryItemKind, name: String, parentId: Uuid? = null): FolderCreateResult {
    val trimmed = name.trim { it.isWhitespace() }
    if (trimmed.isEmpty()) return FolderCreateResult.EmptyName
    return database.writeTransaction {
      if (parentId != null) {
        val parent = dao.find(parentId) ?: return@writeTransaction FolderCreateResult.ParentGone
        if (parent.itemKind != kind) return@writeTransaction FolderCreateResult.WrongKind
      }
      val entity = FolderEntity(ids.newId(), kind, trimmed, parentId, clock.updatedAt(previous = null))
      dao.insert(entity)
      FolderCreateResult.Created(entity.toFolder())
    }
  }

  suspend fun rename(id: Uuid, name: String): FolderRenameResult {
    val trimmed = name.trim { it.isWhitespace() }
    if (trimmed.isEmpty()) return FolderRenameResult.EmptyName
    return database.writeTransaction {
      val existing = dao.find(id) ?: return@writeTransaction FolderRenameResult.Gone
      val updated = existing.copy(name = trimmed, updatedAt = clock.updatedAt(existing.updatedAt))
      dao.update(updated)
      FolderRenameResult.Renamed(updated.toFolder())
    }
  }

  suspend fun move(id: Uuid, newParentId: Uuid?): FolderMoveResult = database.writeTransaction {
    val existing = dao.find(id) ?: return@writeTransaction FolderMoveResult.Gone
    if (newParentId == id) return@writeTransaction FolderMoveResult.Cycle
    if (newParentId != null) {
      val newParent = dao.find(newParentId) ?: return@writeTransaction FolderMoveResult.ParentGone
      if (newParent.itemKind != existing.itemKind) return@writeTransaction FolderMoveResult.WrongKind
      val parents = dao.allOfKind(existing.itemKind).associate { it.id to it.parentId }
      if (wouldCycle(id, newParentId, parents)) return@writeTransaction FolderMoveResult.Cycle
    }
    if (existing.parentId != newParentId) {
      dao.update(existing.copy(parentId = newParentId, updatedAt = clock.updatedAt(existing.updatedAt)))
    }
    FolderMoveResult.Moved
  }

  suspend fun delete(id: Uuid): Boolean = database.writeTransaction {
    val folder = dao.find(id) ?: return@writeTransaction false
    val now = clock.now()
    dao.reparentChildren(fromParentId = id, toParentId = folder.parentId, now = now)
    items.table(folder.itemKind).moveFolderContents(fromFolderId = id, toFolderId = folder.parentId, now = now)
    dao.delete(id)
    tombstones.record(FoldersEntityType, RowKey.Row(id))
    true
  }

  suspend fun moveItem(kind: LibraryItemKind, itemId: Uuid, folderId: Uuid?): ItemFolderResult =
    database.writeTransaction {
      if (folderId != null) {
        val folder = dao.find(folderId) ?: return@writeTransaction ItemFolderResult.FolderGone
        if (folder.itemKind != kind) return@writeTransaction ItemFolderResult.WrongKind
      }
      val updated = items.table(kind).setFolder(itemId, folderId, clock.now())
      if (updated > 0) ItemFolderResult.Moved else ItemFolderResult.ItemGone
    }

  private fun wouldCycle(folderId: Uuid, candidateParentId: Uuid, parents: Map<Uuid, Uuid?>): Boolean {
    var cursor: Uuid? = candidateParentId
    val seen = hashSetOf<Uuid>()
    while (cursor != null && seen.add(cursor)) {
      if (cursor == folderId) return true
      cursor = parents[cursor]
    }
    return false
  }
}
