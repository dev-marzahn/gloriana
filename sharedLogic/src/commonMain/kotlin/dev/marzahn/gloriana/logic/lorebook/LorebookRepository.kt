package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookDao
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookItemRow
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.readTransaction
import dev.marzahn.gloriana.logic.tags.TagChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class LorebookRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: LorebookDao,
  private val attachments: LorebookAttachmentDao,
  private val writes: LorebookWrites,
  private val attachmentWrites: AttachmentWrites,
  private val targets: AttachTargets,
) {
  fun lorebooks(): Flow<List<LorebookItem>> = dao.observeItems().map { rows -> rows.map { it.toItem() } }

  fun lorebook(id: Uuid): Flow<Lorebook?> = dao.observe(id).map { it?.toLorebook() }

  fun attachedTo(target: AttachTarget): Flow<List<LorebookItem>> =
    attachments.observeAttachedTo(target.id).map { rows -> rows.map { it.toItem() } }

  suspend fun lorebooksForChat(chatId: Uuid): List<AppliedLorebook> = database.readTransaction {
    val targetIds = targets.ofChat(chatId).map { it.id }
    eachOnce(
      dao.globalOrAttachedTo(targetIds).map { it.toLorebook() },
      attachments.attachmentsInAttachOrder(targetIds).map { Attachment(it.lorebookId, it.target) },
    )
  }

  suspend fun create(
    lorebook: Lorebook,
    folderId: Uuid?,
    tags: List<String> = emptyList(),
  ): LorebookSaveResult = saving { writes.insert(lorebook, folderId, tags) }

  suspend fun save(lorebook: Lorebook, tags: TagChange = TagChange.Keep): LorebookSaveResult =
    saving { writes.update(lorebook, tags) }

  suspend fun delete(id: Uuid): LorebookDeleteResult = failingAs(LorebookDeleteResult.Failed) {
    if (writes.delete(id)) LorebookDeleteResult.Deleted else LorebookDeleteResult.Gone
  }

  suspend fun attach(lorebookId: Uuid, target: AttachTarget): AttachResult =
    failingAs(AttachResult.Failed) { attachmentWrites.attach(lorebookId, target).asAttachResult() }

  suspend fun detach(lorebookId: Uuid, target: AttachTarget): DetachResult = failingAs(DetachResult.Failed) {
    attachmentWrites.detach(lorebookId, target)
    DetachResult.Detached
  }

  private suspend fun saving(write: suspend () -> LorebookSaveResult): LorebookSaveResult =
    failingAs({ if (it.isStorageFull()) LorebookSaveResult.StorageFull else LorebookSaveResult.Failed }, write)
}

internal fun LorebookItemRow.toItem() = LorebookItem(id, name, global, entryCount)
