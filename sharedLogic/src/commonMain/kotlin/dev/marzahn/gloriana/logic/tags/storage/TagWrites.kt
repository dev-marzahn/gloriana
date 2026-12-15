package dev.marzahn.gloriana.logic.tags.storage

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.LibraryItemTables
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.nameKey
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.tags.TagAttachResult
import dev.marzahn.gloriana.logic.tags.TagCreateResult
import dev.marzahn.gloriana.logic.tags.TagFindOrCreateResult
import dev.marzahn.gloriana.logic.tags.TagRenameResult
import dev.marzahn.gloriana.logic.tags.denormalisedTagsText
import dev.marzahn.gloriana.logic.tags.normaliseTagName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal class TagWrites(
  private val database: GlorianaDatabase,
  private val dao: TagDao,
  private val items: LibraryItemTables,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) : TagLinkStore {
  private val sync = TagLinkSync(dao, items, ids, tombstones)

  suspend fun create(name: String): TagCreateResult {
    val trimmed = normaliseTagName(name)
    if (trimmed.isEmpty()) return TagCreateResult.EmptyName
    val key = nameKey(trimmed)
    return database.writeTransaction {
      if (dao.findByNameKey(key) != null) return@writeTransaction TagCreateResult.NameTaken
      val entity = TagEntity(ids.newId(), trimmed, key, clock.updatedAt(previous = null))
      dao.insertTag(entity)
      TagCreateResult.Created(entity.toTag())
    }
  }

  suspend fun findOrCreate(name: String): TagFindOrCreateResult {
    val trimmed = normaliseTagName(name)
    if (trimmed.isEmpty()) return TagFindOrCreateResult.EmptyName
    return database.writeTransaction { TagFindOrCreateResult.Found(sync.findOrInsert(trimmed, clock.now()).toTag()) }
  }

  suspend fun rename(id: Uuid, name: String): TagRenameResult {
    val trimmed = normaliseTagName(name)
    if (trimmed.isEmpty()) return TagRenameResult.EmptyName
    val key = nameKey(trimmed)
    return database.writeTransaction {
      val existing = dao.find(id) ?: return@writeTransaction TagRenameResult.Gone
      val collision = dao.findByNameKey(key)
      if (collision != null && collision.id != id) return@writeTransaction TagRenameResult.NameTaken
      val updated = existing.copy(name = trimmed, nameKey = key, updatedAt = clock.updatedAt(existing.updatedAt))
      dao.updateTag(updated)
      sync.refreshTagsTextFor(dao.itemTagsOfTag(id))
      TagRenameResult.Renamed(updated.toTag())
    }
  }

  suspend fun delete(id: Uuid): Boolean = database.writeTransaction {
    if (dao.find(id) == null) return@writeTransaction false
    val links = dao.itemTagsOfTag(id)
    dao.deleteItemTagsOfTag(id)
    tombstones.record(ItemTagsEntityType, *links.map { RowKey.JoinRow(it.tagId, it.itemId) }.toTypedArray())
    dao.deleteTag(id)
    tombstones.record(TagsEntityType, RowKey.Row(id))
    sync.refreshTagsTextFor(links)
    true
  }

  suspend fun attach(kind: LibraryItemKind, itemId: Uuid, tagId: Uuid): TagAttachResult = database.writeTransaction {
    if (!items.table(kind).exists(itemId)) return@writeTransaction TagAttachResult.ItemGone
    if (dao.find(tagId) == null) return@writeTransaction TagAttachResult.TagGone
    dao.insertItemTag(ItemTagEntity(tagId, kind, itemId, dao.nextPosition(kind, itemId), clock.now()))
    sync.refreshTagsText(kind, itemId)
    TagAttachResult.Attached
  }

  suspend fun detach(kind: LibraryItemKind, itemId: Uuid, tagId: Uuid): Boolean = database.writeTransaction {
    if (dao.deleteItemTag(tagId, itemId) == 0) return@writeTransaction false
    tombstones.record(ItemTagsEntityType, RowKey.JoinRow(tagId, itemId))
    sync.refreshTagsText(kind, itemId)
    true
  }

  suspend fun setTagIds(kind: LibraryItemKind, itemId: Uuid, tagIds: Set<Uuid>): TagAttachResult =
    database.writeTransaction {
      if (!items.table(kind).exists(itemId)) return@writeTransaction TagAttachResult.ItemGone
      val existing = tagIds.toList().chunked(KEYS_PER_QUERY).flatMapTo(HashSet()) { dao.existingIds(it) }
      if (existing.size != tagIds.size) return@writeTransaction TagAttachResult.TagGone
      sync.syncUnorderedLinks(kind, itemId, tagIds, clock.now(), UnusedTags.Keep)
      TagAttachResult.Attached
    }

  override fun observeTagNamesOf(kind: LibraryItemKind, itemId: Uuid): Flow<List<String>> =
    dao.observeForItem(kind, itemId).map { rows -> rows.map { it.name } }

  override suspend fun tagNamesOf(kind: LibraryItemKind, itemId: Uuid): List<String> =
    dao.tagNamesForItem(kind, itemId)

  override suspend fun replaceForItem(kind: LibraryItemKind, itemId: Uuid, tagNames: List<String>) {
    database.writeTransaction {
      val now = clock.now()
      val uniqueNames = linkedMapOf<String, String>()
      tagNames.forEach { raw ->
        val trimmed = normaliseTagName(raw)
        if (trimmed.isNotEmpty()) {
          val key = nameKey(trimmed)
          if (key !in uniqueNames) uniqueNames[key] = trimmed
        }
      }
      val desiredIds = uniqueNames.values.map { sync.findOrInsert(it, now).id }
      sync.replaceOrderedLinks(kind, itemId, desiredIds, now, UnusedTags.Prune)
    }
  }

  override suspend fun inDeleteOfItem(kind: LibraryItemKind, itemId: Uuid) {
    database.writeTransaction {
      val links = dao.itemTagsOfItem(kind, itemId)
      if (links.isEmpty()) return@writeTransaction
      dao.deleteItemTagsOfItem(kind, itemId)
      tombstones.record(ItemTagsEntityType, *links.map { RowKey.JoinRow(it.tagId, it.itemId) }.toTypedArray())
      sync.applyUnusedTags(links.map { it.tagId }, UnusedTags.Prune)
    }
  }
}

private enum class UnusedTags { Keep, Prune }

private class TagLinkSync(
  private val dao: TagDao,
  private val items: LibraryItemTables,
  private val ids: IdFactory,
  private val tombstones: Tombstones,
) {
  suspend fun findOrInsert(trimmed: String, now: Long): TagEntity {
    val key = nameKey(trimmed)
    dao.findByNameKey(key)?.let { return it }
    val created = TagEntity(ids.newId(), trimmed, key, now)
    dao.insertTag(created)
    return created
  }

  suspend fun syncUnorderedLinks(
    kind: LibraryItemKind,
    itemId: Uuid,
    desiredIds: Set<Uuid>,
    now: Long,
    unusedTags: UnusedTags,
  ) {
    val currentIds = dao.itemTagsOfItem(kind, itemId).mapTo(HashSet()) { it.tagId }
    val removed = currentIds - desiredIds
    val added = desiredIds - currentIds
    removeLinks(itemId, removed, unusedTags)
    var nextPosition = dao.nextPosition(kind, itemId)
    added.forEach { tagId ->
      dao.insertItemTag(ItemTagEntity(tagId, kind, itemId, nextPosition++, now))
    }
    refreshTagsText(kind, itemId)
  }

  suspend fun replaceOrderedLinks(
    kind: LibraryItemKind,
    itemId: Uuid,
    desiredIds: List<Uuid>,
    now: Long,
    unusedTags: UnusedTags,
  ) {
    val currentByTag = dao.itemTagsOfItem(kind, itemId).associateBy { it.tagId }
    val desiredSet = desiredIds.toSet()
    val removed = currentByTag.keys - desiredSet
    removeLinks(itemId, removed, unusedTags)
    desiredIds.forEachIndexed { position, tagId ->
      val existing = currentByTag[tagId]
      when {
        existing == null -> dao.insertItemTag(ItemTagEntity(tagId, kind, itemId, position, now))
        existing.position != position -> dao.updateItemTagPosition(tagId, itemId, position, now)
      }
    }
    refreshTagsText(kind, itemId)
  }

  suspend fun applyUnusedTags(candidateIds: Collection<Uuid>, policy: UnusedTags) {
    if (policy != UnusedTags.Prune) return
    val unused = candidateIds.filterNot { dao.hasAnyItem(it) }
    unused.forEach { dao.deleteTag(it) }
    tombstones.record(TagsEntityType, *unused.map(RowKey::Row).toTypedArray())
  }

  suspend fun refreshTagsTextFor(links: List<ItemTagEntity>) {
    links.forEach { link -> refreshTagsText(link.itemKind, link.itemId) }
  }

  suspend fun refreshTagsText(kind: LibraryItemKind, itemId: Uuid) {
    val searchable = items.searchable(kind) ?: return
    val text = denormalisedTagsText(dao.tagNamesForItem(kind, itemId))
    searchable.setTagsText(itemId, text)
  }

  private suspend fun removeLinks(itemId: Uuid, removed: Set<Uuid>, unusedTags: UnusedTags) {
    removed.forEach { tagId -> dao.deleteItemTag(tagId, itemId) }
    tombstones.record(ItemTagsEntityType, *removed.map { RowKey.JoinRow(it, itemId) }.toTypedArray())
    applyUnusedTags(removed, unusedTags)
  }
}
