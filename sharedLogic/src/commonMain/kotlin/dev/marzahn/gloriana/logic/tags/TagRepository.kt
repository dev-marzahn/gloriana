package dev.marzahn.gloriana.logic.tags

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.storage.TagDao
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class TagRepository internal constructor(
  internal val dao: TagDao,
  private val writes: TagWrites,
) {
  fun tags(): Flow<List<Tag>> = dao.observeAll().map { rows -> rows.map { it.toTag() } }

  fun tagsOf(kind: LibraryItemKind, itemId: Uuid): Flow<List<Tag>> =
    dao.observeForItem(kind, itemId).map { rows -> rows.map { it.toTag() } }

  suspend fun currentTagsOf(kind: LibraryItemKind, itemId: Uuid): List<Tag> =
    dao.tagsForItem(kind, itemId).map { it.toTag() }

  suspend fun create(name: String): TagCreateResult = writes.create(name)

  suspend fun findOrCreate(name: String): TagFindOrCreateResult = writes.findOrCreate(name)

  suspend fun rename(id: Uuid, name: String): TagRenameResult = writes.rename(id, name)

  suspend fun delete(id: Uuid): Boolean = writes.delete(id)

  suspend fun attach(kind: LibraryItemKind, itemId: Uuid, tagId: Uuid): TagAttachResult =
    writes.attach(kind, itemId, tagId)

  suspend fun detach(kind: LibraryItemKind, itemId: Uuid, tagId: Uuid): Boolean = writes.detach(kind, itemId, tagId)

  suspend fun setTagIds(kind: LibraryItemKind, itemId: Uuid, tagIds: Set<Uuid>): TagAttachResult =
    writes.setTagIds(kind, itemId, tagIds)

  suspend fun replaceTagNames(kind: LibraryItemKind, itemId: Uuid, tagNames: List<String>) =
    writes.replaceForItem(kind, itemId, tagNames)
}

fun TagRepository.tagsWithCounts(kind: LibraryItemKind? = null): Flow<List<TagWithCount>> {
  val rows = if (kind == null) dao.observeAllWithCounts() else dao.observeForKindWithCounts(kind)
  return rows.map { list -> list.map { TagWithCount(Tag(it.id, it.name), it.itemCount) } }
}
