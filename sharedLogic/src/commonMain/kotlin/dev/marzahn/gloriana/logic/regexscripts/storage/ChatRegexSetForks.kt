package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.ChatRegexSetFork
import kotlin.uuid.Uuid

internal class ChatRegexSetForks(
  private val dao: RegexSetDao,
) : ChatRegexSetFork {
  override suspend fun inForkOfChat(sourceChatId: Uuid, targetChatId: Uuid, now: Long) {
    dao.attachmentsOfChat(sourceChatId).forEach { attachment ->
      dao.upsertAttachment(attachment.copy(chatId = targetChatId, updatedAt = now))
    }
  }
}
