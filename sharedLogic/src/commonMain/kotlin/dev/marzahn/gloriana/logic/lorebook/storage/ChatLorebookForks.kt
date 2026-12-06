package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.storage.ChatLorebookFork
import kotlin.uuid.Uuid

internal class ChatLorebookForks(
  private val attachments: LorebookAttachmentDao,
) : ChatLorebookFork {
  override suspend fun inForkOfChat(sourceChatId: Uuid, targetChatId: Uuid, now: Long) {
    attachments.attachmentsInAttachOrder(listOf(sourceChatId)).forEach { attachment ->
      attachments.insert(attachment.copy(targetId = targetChatId, updatedAt = now))
    }
  }
}
