package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.AttachTargets
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class AttachmentWrites(
  private val database: GlorianaDatabase,
  private val lorebooks: LorebookDao,
  private val dao: LorebookAttachmentDao,
  private val targets: AttachTargets,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  suspend fun attach(lorebookId: Uuid, target: AttachTarget): Boolean = database.writeTransaction {
    val bothExist = lorebooks.find(lorebookId) != null && targets.exists(target)
    if (bothExist && dao.attachment(lorebookId, target.id) == null) {
      dao.insert(LorebookAttachmentEntity.attachedNow(lorebookId, target, clock.now()))
    }
    bothExist
  }

  suspend fun attachBroughtByFile(lorebookId: Uuid, characterId: Uuid): Boolean = database.writeTransaction {
    attach(lorebookId, AttachTarget.Character(characterId)).also { attached ->
      if (attached) dao.markBroughtByFile(lorebookId, characterId, clock.now())
    }
  }

  suspend fun pickForCard(lorebookId: Uuid, characterId: Uuid): Boolean = database.writeTransaction {
    (dao.attachment(lorebookId, characterId)?.target is AttachTarget.Character).also { attached ->
      if (attached) dao.markPickedForCard(lorebookId, characterId, clock.now())
    }
  }

  suspend fun detach(lorebookId: Uuid, target: AttachTarget) = database.writeTransaction {
    if (dao.delete(lorebookId, target.id) > 0) {
      tombstones.record(LorebookAttachmentsEntityType, RowKey.JoinRow(lorebookId, target.id))
    }
  }
}
