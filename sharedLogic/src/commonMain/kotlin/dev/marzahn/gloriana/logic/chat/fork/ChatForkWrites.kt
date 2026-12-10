package dev.marzahn.gloriana.logic.chat.fork

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import dev.marzahn.gloriana.logic.chat.storage.ChatRows
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.MessageWithSwipes
import dev.marzahn.gloriana.logic.chat.storage.SwipeDraftDao
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.ChatLorebookFork
import dev.marzahn.gloriana.logic.storage.ChatRegexSetFork
import dev.marzahn.gloriana.logic.storage.ChatRenderingFork
import dev.marzahn.gloriana.logic.storage.ChatSnippetFork
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ChatForkWrites(
  private val database: GlorianaDatabase,
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val snippets: ChatSnippetFork,
  private val lorebooks: ChatLorebookFork,
  private val regexSets: ChatRegexSetFork,
  private val rendering: ChatRenderingFork,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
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
      val newChatId = copyIntoNewChat(rows, copied, titleFor, clock.now())
      ForkResult.Forked(newChatId, leftOutGenerating = targetGenerating)
    }

  private suspend fun copyIntoNewChat(
    source: ChatRows,
    messages: List<MessageWithSwipes>,
    titleFor: (String) -> String,
    now: Long,
  ): Uuid {
    val newChatId = ids.newId()
    chats.insert(source.chat.copy(id = newChatId, title = titleFor(source.chat.title), updatedAt = now))
    source.characters.forEach { character ->
      chats.insert(character.copy(chatId = newChatId, updatedAt = now))
    }
    val copiedMessageIds = insertMessages(newChatId, messages, now)
    faults.reached(ChatWritePoint.ForkMessagesWritten)
    lorebooks.inForkOfChat(source.chat.id, newChatId, now)
    regexSets.inForkOfChat(source.chat.id, newChatId, now)
    rendering.inForkOfChat(source.chat.id, newChatId, copiedMessageIds, now)
    messages.lastOrNull()?.message?.position?.let { cutoff ->
      snippets.inForkOfChat(source.chat.id, newChatId, cutoff, now)
    }
    return newChatId
  }

  private suspend fun insertMessages(newChatId: Uuid, messages: List<MessageWithSwipes>, now: Long): Map<Uuid, Uuid> {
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
    return copied.associate { it.sourceId to it.message.id }
  }
}

private data class CopiedMessage(
  val sourceId: Uuid,
  val message: MessageEntity,
  val swipes: List<SwipeEntity>,
)
