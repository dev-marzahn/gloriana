package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class AttachmentRows(
  private val lorebooks: LorebookDao,
  private val dao: LorebookAttachmentDao,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  suspend fun attach(lorebookId: Uuid, target: AttachTarget): Boolean {
    val lorebookExists = lorebooks.find(lorebookId) != null
    if (lorebookExists && dao.attachment(lorebookId, target.id) == null) {
      dao.insert(LorebookAttachmentEntity.attachedNow(lorebookId, target, clock.now()))
    }
    return lorebookExists
  }

  suspend fun markBroughtByFile(lorebookId: Uuid, characterId: Uuid) =
    dao.markBroughtByFile(lorebookId, characterId, clock.now())

  suspend fun pickForCard(lorebookId: Uuid, characterId: Uuid): Boolean {
    val attached = dao.attachment(lorebookId, characterId)?.target is AttachTarget.Character
    if (attached) {
      val now = clock.now()
      dao.markPickedForCard(lorebookId, characterId, now)
      dao.setCardLorebookNone(characterId, none = false, now)
    }
    return attached
  }

  suspend fun pickNoneForCard(characterId: Uuid) {
    val now = clock.now()
    dao.clearPickedForCard(characterId, now)
    dao.setCardLorebookNone(characterId, none = true, now)
  }

  suspend fun detach(lorebookId: Uuid, target: AttachTarget) {
    if (target is AttachTarget.Character) dao.cardLorebookNoneIfItIs(lorebookId, target.id, clock.now())
    if (dao.delete(lorebookId, target.id) > 0) {
      tombstones.record(LorebookAttachmentsEntityType, RowKey.JoinRow(lorebookId, target.id))
    }
  }
}
