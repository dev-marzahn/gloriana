package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.folders.storage.hasFolder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.lorebook.LorebookWritePoint
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.tags.TagChange
import kotlin.uuid.Uuid

internal class LorebookWrites(
  private val database: GlorianaDatabase,
  private val dao: LorebookDao,
  private val attachments: LorebookAttachmentDao,
  private val timedStates: LorebookTimedStateDao,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
  private val tags: TagLinkStore,
) {
  suspend fun insert(
    lorebook: Lorebook,
    folderId: Uuid?,
    tagNames: List<String> = emptyList(),
  ): LorebookSaveResult = database.writeTransaction {
    refusedIfEntriesOfOtherLorebooks(lorebook) ?: run {
      val now = clock.now()
      val resolvedFolder = folderId?.takeIf { database.folderDao().hasFolder(LibraryItemKind.Lorebook, it) }
      dao.insert(
        lorebook.toEntity(
          createdAt = now,
          updatedAt = clock.updatedAt(previous = null, now),
          folderId = resolvedFolder,
        ),
      )
      faults.reached(LorebookWritePoint.RowWritten)
      writeEntries(lorebook, previous = emptyList(), now)
      if (tagNames.isNotEmpty()) tags.replaceForItem(LibraryItemKind.Lorebook, lorebook.id, tagNames)
      LorebookSaveResult.Saved(lorebook.id)
    }
  }

  suspend fun update(lorebook: Lorebook, tagChange: TagChange = TagChange.Keep): LorebookSaveResult =
    database.writeTransaction {
      val previous = dao.find(lorebook.id) ?: return@writeTransaction LorebookSaveResult.Gone
      refusedIfEntriesOfOtherLorebooks(lorebook) ?: run {
        val now = clock.now()
        dao.update(
          lorebook.toEntity(
            createdAt = previous.createdAt,
            updatedAt = clock.updatedAt(previous.updatedAt, now),
            folderId = previous.folderId,
            favourite = previous.favourite,
            tagsText = previous.tagsText,
          ),
        )
        faults.reached(LorebookWritePoint.RowWritten)
        writeEntries(lorebook, dao.entriesOf(lorebook.id), now)
        if (tagChange is TagChange.Replace) tags.replaceForItem(LibraryItemKind.Lorebook, lorebook.id, tagChange.names)
        LorebookSaveResult.Saved(lorebook.id)
      }
    }

  suspend fun delete(id: Uuid): Boolean = database.writeTransaction {
    if (dao.find(id) == null) return@writeTransaction false
    val now = clock.now()
    timedStates.tombstoneOfLorebook(id, now)
    timedStates.deleteOfLorebook(id)
    dao.tombstoneEntriesOf(id, now)
    dao.deleteEntriesOf(id)
    attachments.cardLorebookNoneWhereItIs(id, now)
    attachments.tombstoneAttachmentsOf(id, now)
    attachments.deleteAttachmentsOf(id)
    tags.inDeleteOfItem(LibraryItemKind.Lorebook, id)
    faults.reached(LorebookWritePoint.DeleteChildrenRemoved)
    dao.tombstoneLorebook(id, now)
    dao.delete(id)
    true
  }

  private suspend fun refusedIfEntriesOfOtherLorebooks(lorebook: Lorebook): LorebookSaveResult? {
    val taken = lorebook.entries.map { it.id }.chunked(KEYS_PER_QUERY).flatMapTo(HashSet()) {
      dao.entryIdsOfOtherLorebooks(lorebook.id, it)
    }
    return if (taken.isEmpty()) null else LorebookSaveResult.EntriesOfAnotherLorebook(taken)
  }

  private suspend fun writeEntries(lorebook: Lorebook, previous: List<LorebookEntryEntity>, now: Long) {
    val kept = lorebook.entries.mapTo(HashSet()) { it.id }
    removeEntries(previous.map { it.id }.filterNot(kept::contains), now)
    faults.reached(LorebookWritePoint.EntriesRemoved)
    val previousById = previous.associateBy { it.id }
    dao.upsertEntries(
      lorebook.entries.mapIndexedNotNull { indexInBook, entry ->
        val before = previousById[entry.id]
        if (before != null && before.indexInBook == indexInBook && before.fields == entry.fields) {
          null
        } else {
          LorebookEntryEntity(entry.id, lorebook.id, indexInBook, entry.fields, clock.updatedAt(before?.updatedAt, now))
        }
      },
    )
  }

  private suspend fun removeEntries(ids: List<Uuid>, now: Long) {
    ids.chunked(KEYS_PER_QUERY).forEach { chunk ->
      timedStates.tombstoneOfEntries(chunk, now)
      timedStates.deleteOfEntries(chunk)
      dao.tombstoneEntries(chunk, now)
      dao.deleteEntries(chunk)
    }
  }
}

private fun Lorebook.toEntity(
  createdAt: Long,
  updatedAt: Long,
  folderId: Uuid? = null,
  favourite: Boolean = false,
  tagsText: String = "",
) = LorebookEntity(id, name, global, extra, createdAt, updatedAt, folderId, favourite, tagsText)
