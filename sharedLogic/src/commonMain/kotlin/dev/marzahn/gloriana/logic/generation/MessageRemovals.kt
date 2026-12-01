package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.RecallResult
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

class MessageRemovals internal constructor(
  private val chats: ChatRepository,
  private val messages: MessageActions,
  private val live: LiveReplies,
  private val run: ReplyRun,
) {
  suspend fun deleteMessages(chatId: Uuid, messageIds: Set<Uuid>): MessageActionResult = discardingTaken(
    chatId,
    takes = { it.draft.messageId in messageIds },
    removed = { it == MessageActionResult.Done },
  ) { messages.deleteMessages(chatId, messageIds) }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult {
    if (!chats.holdsMessage(chatId, messageId)) return RecallResult.Gone
    return discardingTaken(chatId, takes = { true }, removed = { it is RecallResult.Recalled }) {
      messages.recall(chatId, messageId)
    }
  }

  private suspend fun <T> discardingTaken(
    chatId: Uuid,
    takes: (RunningReply) -> Boolean,
    removed: (T) -> Boolean,
    remove: suspend () -> T,
  ): T {
    val claim = live.claimDiscarding(chatId, takes) ?: return remove()
    val outcome = runCatching { remove() }
    try {
      val discarded = claim.discarded
      if (discarded != null && outcome.getOrNull()?.let(removed) != true) {
        withContext(NonCancellable) { run.keepIfNotSaved(discarded) }
      }
    } finally {
      live.release(chatId)
    }
    return outcome.getOrThrow()
  }
}
