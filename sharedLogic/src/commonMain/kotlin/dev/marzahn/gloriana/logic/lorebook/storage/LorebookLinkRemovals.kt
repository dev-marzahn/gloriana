package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class LorebookLinkRemovals(
  private val attachments: LorebookAttachmentDao,
  private val timedStates: LorebookTimedStateDao,
  private val clock: UpdatedAtClock,
) : LorebookLinkRemoval {
  override suspend fun inDeleteOfCharacter(characterId: Uuid) = removeAttachmentsTo(characterId, clock.now())

  override suspend fun inDeleteOfPersona(personaId: Uuid) = removeAttachmentsTo(personaId, clock.now())

  override suspend fun inDeleteOfChat(chatId: Uuid) {
    val now = clock.now()
    removeAttachmentsTo(chatId, now)
    timedStates.tombstoneOfChat(chatId, now)
    timedStates.deleteOfChat(chatId)
  }

  private suspend fun removeAttachmentsTo(targetId: Uuid, now: Long) {
    attachments.tombstoneAttachmentsTo(targetId, now)
    attachments.deleteAttachmentsTo(targetId)
  }
}
