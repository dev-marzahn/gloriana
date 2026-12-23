package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.ChatRegexSetRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import kotlin.uuid.Uuid

internal class ChatRegexSetRemovals(
  private val dao: RegexSetDao,
  private val tombstones: Tombstones,
) : ChatRegexSetRemoval {
  override suspend fun inDeleteOfChat(chatId: Uuid) {
    val attachments = dao.attachmentsOfChat(chatId)
    if (attachments.isEmpty()) return
    dao.deleteAttachmentsOfChat(chatId)
    tombstones.recordDetached(attachments)
  }
}

internal suspend fun Tombstones.recordDetached(attachments: List<ChatRegexSetEntity>) =
  record(ChatRegexSetsEntityType, attachments.map { RowKey.JoinRow(it.chatId, it.setId) })
