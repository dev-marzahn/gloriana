package dev.marzahn.gloriana.logic.chat.fork

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ChatForkWrites(
  private val database: GlorianaDatabase,
  private val copy: ChatRowsCopy,
  private val clock: UpdatedAtClock,
) {
  private val chats = database.chatDao()
  private val drafts = database.swipeDraftDao()

  suspend fun fork(chatId: Uuid, messageId: Uuid, titleFor: (String) -> String): ForkResult =
    database.writeTransaction {
      val rows = chats.rows(chatId) ?: return@writeTransaction ForkResult.ChatGone
      if (rows.characters.isEmpty()) return@writeTransaction ForkResult.CharacterGone
      val messages = chats.messagesWithSwipes(chatId)
      val target = messages.find { it.message.id == messageId } ?: return@writeTransaction ForkResult.MessageGone
      val generatingIds = drafts.messageIdsOfChat(chatId).toSet()
      val targetGenerating = target.message.id in generatingIds
      val copied = messages
        .filter { it.message.position <= target.message.position }
        .filterNot { it.message.id in generatingIds }
      val newChatId = copy.intoNewChat(rows, copied, titleFor(rows.chat.title), clock.now())
      ForkResult.Forked(newChatId, leftOutGenerating = targetGenerating)
    }
}
