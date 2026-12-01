package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.AttachTargets
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class AttachmentWrites(
  private val database: GlorianaDatabase,
  private val rows: AttachmentRows,
  private val targets: AttachTargets,
) {
  suspend fun attach(lorebookId: Uuid, target: AttachTarget): Boolean = database.writeTransaction {
    targets.exists(target) && rows.attach(lorebookId, target)
  }

  suspend fun attachBroughtByFile(lorebookId: Uuid, characterId: Uuid): Boolean = database.writeTransaction {
    attach(lorebookId, AttachTarget.Character(characterId)).also { attached ->
      if (attached) rows.markBroughtByFile(lorebookId, characterId)
    }
  }

  suspend fun pickForCard(lorebookId: Uuid, characterId: Uuid): Boolean = database.writeTransaction {
    rows.pickForCard(lorebookId, characterId)
  }

  suspend fun detach(lorebookId: Uuid, target: AttachTarget) = database.writeTransaction {
    rows.detach(lorebookId, target)
  }
}
