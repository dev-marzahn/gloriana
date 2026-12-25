package dev.marzahn.gloriana.logic.chat.fork

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import dev.marzahn.gloriana.logic.chat.storage.ChatRows
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.MessageWithSwipes
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatLinkedForks
import dev.marzahn.gloriana.logic.storage.ForkedMessages
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlin.uuid.Uuid

internal class ChatRowsCopy(
  private val chats: ChatDao,
  private val ids: IdFactory,
  private val linked: ChatLinkedForks,
  private val faults: Faults,
) {
  suspend fun intoNewChat(source: ChatRows, messages: List<MessageWithSwipes>, title: String, now: Long): Uuid {
    val newChatId = ids.newId()
    chats.insert(source.chat.copy(id = newChatId, title = title, updatedAt = now))
    source.characters.forEach { character ->
      chats.insert(character.copy(chatId = newChatId, updatedAt = now))
    }
    val copied = insertMessages(newChatId, messages, now)
    faults.reached(ChatWritePoint.ForkMessagesWritten)
    linked.inForkOfChat(source.chat.id, newChatId, copied, now)
    return newChatId
  }

  private suspend fun insertMessages(newChatId: Uuid, messages: List<MessageWithSwipes>, now: Long): ForkedMessages {
    val copied = messages.map { row ->
      val newMessageId = ids.newId()
      CopiedMessage(
        sourceId = row.message.id,
        message = row.message.copy(id = newMessageId, chatId = newChatId, updatedAt = now),
        swipes = row.swipes.map { swipe ->
          swipe.copy(id = ids.newId(), messageId = newMessageId, failedLogId = null, updatedAt = now)
        },
      )
    }
    chats.insertMessages(copied.map(CopiedMessage::message))
    chats.insertSwipes(copied.flatMap(CopiedMessage::swipes))
    return ForkedMessages(copied.associate { it.sourceId to it.message.id }, copied.lastOrNull()?.message?.position)
  }
}

private data class CopiedMessage(
  val sourceId: Uuid,
  val message: MessageEntity,
  val swipes: List<SwipeEntity>,
)
