package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.RecallResult
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

class MessageRemovals internal constructor(
  private val chats: ChatRepository,
  private val messages: MessageActions,
  private val live: LiveReplies,
  private val run: ReplyRun,
) {
  suspend fun deleteMessages(chatId: Uuid, messageIds: Set<Uuid>): MessageActionResult {
    val result = discardingTaken(
      chatId,
      takes = { it.draft.messageId in messageIds },
      removed = { it == MessageActionResult.Done },
    ) { messages.deleteMessages(chatId, messageIds) }
    if (result == MessageActionResult.Done) {
      forgetSettledReplyOfRemoved(chatId) { it in messageIds }
      live.heldFailures.forgetMessages(chatId, messageIds)
    }
    return result
  }

  suspend fun recall(chatId: Uuid, messageId: Uuid): RecallResult {
    if (!chats.holdsMessage(chatId, messageId)) return RecallResult.Gone
    val result = discardingTaken(chatId, takes = { true }, removed = { it is RecallResult.Recalled }) {
      messages.recall(chatId, messageId)
    }
    if (result is RecallResult.Recalled) forgetSettledReplyOfRemoved(chatId) { !chats.holdsMessage(chatId, it) }
    return result
  }

  private suspend fun forgetSettledReplyOfRemoved(chatId: Uuid, removed: suspend (messageId: Uuid) -> Boolean) {
    val shown = live.replies.first()[chatId] ?: return
    if (removed(shown.messageId)) live.settledReplies.change { if (it[chatId] == shown) it - chatId else it }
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
