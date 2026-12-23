package dev.marzahn.gloriana.logic.folders

import androidx.room.RoomRawQuery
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
import dev.marzahn.gloriana.logic.storage.localeNameComparator
import dev.marzahn.gloriana.logic.storage.nameThenIdComparator
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.storage.tableName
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
    dao.observeAll(kind).map { rows -> rows.sortedByLocaleName().map { it.toFolder() } }

  fun folder(id: Uuid): Flow<Folder?> = dao.observe(id).map { it?.toFolder() }

  fun folderOf(kind: LibraryItemKind, itemId: Uuid): Flow<Uuid?> = items.table(kind).observeFolder(itemId)

  fun directItemCounts(kind: LibraryItemKind): Flow<Map<Uuid, Int>> {
    val table = kind.tableName()
    val query = RoomRawQuery(
      "SELECT folderId, COUNT(*) AS itemCount FROM $table WHERE folderId IS NOT NULL GROUP BY folderId",
    )
    return database.invalidationTracker.createFlow(table, emitInitialState = true).map {
      dao.folderItemCounts(query).associate { count -> count.folderId to count.itemCount }
    }
  }

  suspend fun deletePreview(id: Uuid): FolderDeletePreview? = database.readTransaction {
    val folder = dao.find(id) ?: return@readTransaction null
    val all = dao.allOfKind(folder.itemKind)
    val parentName = folder.parentId?.let { parentId -> all.firstOrNull { it.id == parentId }?.name }
    val children = sortedChildren(all, folder.id)
    val siblingsInNewParent = all.filter { it.parentId == folder.parentId && it.id != folder.id }
    val renames = resolveDeleteRenames(children, siblingsInNewParent)
    val directItemCount = dao.countInFolder(folder.itemKind, folder.id)
    FolderDeletePreview(
      folder = folder.toFolder(),
      parentName = parentName,
      directItemCount = directItemCount,
      directFolderCount = children.size,
      renames = renames,
    )
  }

  suspend fun descendantIdsOf(kind: LibraryItemKind, folderId: Uuid): Set<Uuid> = database.readTransaction {
    val root = dao.find(folderId)
    if (root == null || root.itemKind != kind) return@readTransaction emptySet()
    descendantIdsIn(dao.allOfKind(kind).map { it.toFolder() }, folderId)
  }

  suspend fun create(kind: LibraryItemKind, name: String, parentId: Uuid? = null): FolderCreateResult {
    val trimmed = name.trim { it.isWhitespace() }
    if (trimmed.isEmpty()) return FolderCreateResult.EmptyName
    return database.writeTransaction {
      if (parentId != null) {
        val parent = dao.find(parentId) ?: return@writeTransaction FolderCreateResult.ParentGone
        if (parent.itemKind != kind) return@writeTransaction FolderCreateResult.WrongKind
      }
      if (hasSiblingWithName(dao.allOfKind(kind).map { it.toFolder() }, parentId, trimmed)) {
        return@writeTransaction FolderCreateResult.DuplicateName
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
      val all = dao.allOfKind(existing.itemKind).map { it.toFolder() }
      if (hasSiblingWithName(all, existing.parentId, trimmed, excludingId = id)) {
        return@writeTransaction FolderRenameResult.DuplicateName
      }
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
      val all = dao.allOfKind(existing.itemKind).map { it.toFolder() }
      if (hasSiblingWithName(all, newParentId, existing.name, excludingId = id)) {
        return@writeTransaction FolderMoveResult.DuplicateName
      }
      dao.update(existing.copy(parentId = newParentId, updatedAt = clock.updatedAt(existing.updatedAt)))
    }
    FolderMoveResult.Moved
  }

  suspend fun delete(id: Uuid): DeletedFolder? = database.writeTransaction {
    val folder = dao.find(id) ?: return@writeTransaction null
    val now = clock.now()
    val all = dao.allOfKind(folder.itemKind)
    val descendants = descendantIdsIn(all.map { it.toFolder() }, folder.id)
    val children = sortedChildren(all, folder.id)
    val siblingsInNewParent = all.filter { it.parentId == folder.parentId && it.id != folder.id }
    val renameById = resolveDeleteRenames(children, siblingsInNewParent).associateBy { it.folderId }
    for (child in children) {
      val newName = renameById[child.id]?.toName ?: child.name
      dao.update(
        child.copy(
          name = newName,
          parentId = folder.parentId,
          updatedAt = clock.updatedAt(child.updatedAt, now),
        ),
      )
    }
    items.table(folder.itemKind).moveFolderContents(fromFolderId = id, toFolderId = folder.parentId, now = now)
    dao.delete(id)
    tombstones.record(FoldersEntityType, RowKey.Row(id))
    DeletedFolder(folder.toFolder(), descendants)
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
}

private suspend fun FolderDao.countInFolder(kind: LibraryItemKind, folderId: Uuid): Int {
  val query = RoomRawQuery("SELECT COUNT(*) FROM ${kind.tableName()} WHERE folderId = ?") { statement ->
    statement.bindBlob(1, folderId.toByteArray())
  }
  return countInFolder(query)
}

private fun List<FolderEntity>.sortedByLocaleName(
  nameComparator: Comparator<String> = localeNameComparator(),
): List<FolderEntity> = sortedWith(nameThenIdComparator(FolderEntity::name, FolderEntity::id, nameComparator))

private fun sortedChildren(all: List<FolderEntity>, parentId: Uuid): List<FolderEntity> =
  all.filter { it.parentId == parentId }.sortedByLocaleName()

private fun resolveDeleteRenames(
  children: List<FolderEntity>,
  siblingsInNewParent: List<FolderEntity>,
): List<FolderRenamePlan> {
  val parentNames = siblingsInNewParent.mapTo(hashSetOf()) { it.name.lowercase() }
  val occupied = HashSet(parentNames)
  val colliding = mutableListOf<FolderEntity>()
  for (child in children) {
    val key = child.name.lowercase()
    if (key in parentNames) colliding.add(child) else occupied.add(key)
  }
  val renames = mutableListOf<FolderRenamePlan>()
  for (child in colliding) {
    var suffix = 2
    var candidate = "${child.name} ($suffix)"
    while (!occupied.add(candidate.lowercase())) {
      suffix++
      candidate = "${child.name} ($suffix)"
    }
    renames.add(FolderRenamePlan(child.id, child.name, candidate))
  }
  return renames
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
