package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentDao
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class CardLorebooks internal constructor(
  private val dao: LorebookAttachmentDao,
  private val writes: AttachmentWrites,
) {
  fun embeddedIn(characterId: Uuid): Flow<Uuid?> = dao.observeCardLorebook(characterId)

  suspend fun attachBroughtByFile(lorebookId: Uuid, characterId: Uuid): AttachResult =
    failingAs(AttachResult.Failed) { writes.attachBroughtByFile(lorebookId, characterId).asAttachResult() }

  suspend fun pick(lorebookId: Uuid, characterId: Uuid): AttachResult =
    failingAs(AttachResult.Failed) { writes.pickForCard(lorebookId, characterId).asAttachResult() }
}

internal fun Boolean.asAttachResult() = if (this) AttachResult.Attached else AttachResult.Gone
