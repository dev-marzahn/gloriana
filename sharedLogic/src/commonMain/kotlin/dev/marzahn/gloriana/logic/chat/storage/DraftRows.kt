package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class StartedTurn(val userMessageId: Uuid, val reply: ReplyDraft)

internal class DraftRows(
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
) {
  suspend fun startTurn(chatId: Uuid, userText: String, speakingCharacterId: Uuid): StartedTurn {
    val next = (chats.lastMessage(chatId)?.position ?: -1) + 1
    val now = clock.now()
    val userMessage = message(chatId, next, MessageRole.User, speakingCharacterId = null, now)
    chats.insert(userMessage)
    chats.insert(
      SwipeEntity(ids.newId(), userMessage.id, 0, userText, "", SwipeState.Complete, now, failedLogId = null),
    )
    return StartedTurn(userMessage.id, newReply(chatId, next + 1, speakingCharacterId, now))
  }

  suspend fun startReplyTo(userMessage: MessageEntity, speakingCharacterId: Uuid): ReplyDraft =
    newReply(userMessage.chatId, userMessage.position + 1, speakingCharacterId, clock.now())

  suspend fun startSwipe(messageId: Uuid, kind: DraftKind.NewSwipe): ReplyDraft =
    emptyDraft(messageId, kind, clock.now())

  suspend fun startContinuation(continued: SwipeEntity, postfix: ContinuePostfix): ReplyDraft {
    val now = clock.now()
    drafts.supersedeFailedSwipes(continued.messageId, now)
    val startsFrom = ReplyText(continued.text, continued.reasoning)
    return emptyDraft(continued.messageId, DraftKind.Continuation(continued.swipeIndex, postfix), now, startsFrom)
  }

  fun row(draft: ReplyDraft, text: ReplyText): SwipeDraftEntity = draft.entity(text, clock.now())

  private suspend fun newReply(chatId: Uuid, position: Long, speakingCharacterId: Uuid, now: Long): ReplyDraft {
    val reply = message(chatId, position, MessageRole.Character, speakingCharacterId, now)
    chats.insert(reply)
    return emptyDraft(reply.id, DraftKind.Reply, now)
  }

  private suspend fun emptyDraft(
    messageId: Uuid,
    kind: DraftKind,
    now: Long,
    startsFrom: ReplyText = ReplyText.Empty,
  ): ReplyDraft {
    val draft = ReplyDraft(ids.newId(), messageId, kind, startsFrom)
    drafts.upsert(draft.entity(ReplyText.Empty, now))
    return draft
  }

  private fun message(chatId: Uuid, position: Long, role: MessageRole, speakingCharacterId: Uuid?, now: Long) =
    MessageEntity(
      id = ids.newId(),
      chatId = chatId,
      position = position,
      role = role,
      speakingCharacterId = speakingCharacterId,
      hidden = false,
      shownSwipe = 0,
      updatedAt = now,
    )
}

private fun ReplyDraft.entity(text: ReplyText, now: Long) = SwipeDraftEntity(
  id = id,
  messageId = messageId,
  text = withJoint(text).text,
  reasoning = text.reasoning,
  updatedAt = now,
  continuesSwipe = (kind as? DraftKind.Continuation)?.swipeIndex,
)
