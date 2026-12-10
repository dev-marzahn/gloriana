package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.ChatRenderingFork
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlin.uuid.Uuid

internal class ChatRenderingForks(
  private val dao: RenderingStorageDao,
  private val ids: IdFactory,
) : ChatRenderingFork {
  override suspend fun inForkOfChat(
    sourceChatId: Uuid,
    newChatId: Uuid,
    messageIds: Map<Uuid, Uuid>,
    now: Long,
  ) {
    dao.findChatTierOverride(sourceChatId)?.let { existing ->
      dao.upsertChatTierOverride(existing.copy(id = ids.newId(), chatId = newChatId, updatedAt = now))
    }
    val copiedOverrides = dao.messageTierOverridesOfChat(sourceChatId).mapNotNull { existing ->
      val forkedMessageId = messageIds[existing.messageId] ?: return@mapNotNull null
      existing.copy(id = ids.newId(), chatId = newChatId, messageId = forkedMessageId, updatedAt = now)
    }
    if (copiedOverrides.isNotEmpty()) dao.upsertMessageTierOverrides(copiedOverrides)
    dao.findChatScriptsAllowed(sourceChatId)?.let { existing ->
      dao.upsertChatScriptsAllowed(existing.copy(id = ids.newId(), chatId = newChatId, updatedAt = now))
    }
    val copiedBlocks = dao.blockStatesOfChat(sourceChatId).map { existing ->
      existing.copy(id = ids.newId(), chatId = newChatId, updatedAt = now)
    }
    if (copiedBlocks.isNotEmpty()) dao.upsertBlockStates(copiedBlocks)
  }
}
