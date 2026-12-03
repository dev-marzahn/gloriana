package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.AssemblyWritesCommit
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ReplyRows(
  private val database: GlorianaDatabase,
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val settling: DraftSettling,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val assemblyWrites: AssemblyWritesCommit,
) {
  suspend fun startReply(
    chatId: Uuid,
    userText: String,
    speakingCharacterId: Uuid,
    writes: AssemblyWrites,
  ): ReplyDraft? =
    database.writeTransaction {
      if (!chats.exists(chatId)) return@writeTransaction null
      assemblyWrites.commit(chatId, writes)
      val next = (chats.lastMessage(chatId)?.position ?: -1) + 1
      val now = clock.now()
      val userMessage = message(chatId, next, MessageRole.User, speakingCharacterId = null, now)
      chats.insert(userMessage)
      chats.insert(
        SwipeEntity(ids.newId(), userMessage.id, 0, userText, "", SwipeState.Complete, now, failedLogId = null),
      )
      newReply(chatId, next + 1, speakingCharacterId, now)
    }

  suspend fun startRetry(chatId: Uuid, speakingCharacterId: Uuid): ReplyDraft? = database.writeTransaction {
    val last = chats.lastMessage(chatId) ?: return@writeTransaction null
    when (last.role) {
      MessageRole.User -> last.takeUnless { it.hidden }
        ?.let { unanswered -> newReply(chatId, unanswered.position + 1, speakingCharacterId, clock.now()) }
      MessageRole.Character -> last
        .takeIf { reply -> answersTheUser(reply) && keptLeftoverDraft(reply) != DraftSettled.MessageRemoved }
        ?.let { reply -> emptyDraft(reply.id, DraftKind.Reply, clock.now()) }
    }
  }

  private suspend fun newReply(chatId: Uuid, position: Long, speakingCharacterId: Uuid, now: Long): ReplyDraft {
    val reply = message(chatId, position, MessageRole.Character, speakingCharacterId, now)
    chats.insert(reply)
    return emptyDraft(reply.id, DraftKind.Reply, now)
  }

  suspend fun startSwipe(chatId: Uuid, messageId: Uuid): ReplyDraft? = database.writeTransaction {
    chats.lastMessage(chatId)
      ?.takeIf { reply -> reply.id == messageId && reply.role == MessageRole.Character && answersTheUser(reply) }
      ?.takeIf { reply -> keptLeftoverDraft(reply) != DraftSettled.MessageRemoved }
      ?.let { reply -> emptyDraft(reply.id, DraftKind.Swipe, clock.now()) }
  }

  suspend fun startContinue(chatId: Uuid, messageId: Uuid, postfix: ContinuePostfix): ReplyDraft? =
    database.writeTransaction {
      val last = chats.lastMessage(chatId)
        ?.takeIf { it.id == messageId && it.role == MessageRole.Character && !it.hidden }
        ?.takeIf { keptLeftoverDraft(it) != DraftSettled.MessageRemoved }
        ?.let { drafts.message(it.id) }
        ?: return@writeTransaction null
      drafts.swipe(last.id, last.shownSwipe)
        ?.takeIf { it.text.isNotEmpty() }
        ?.let { continued ->
          val startsFrom = ReplyText(continued.text, continued.reasoning)
          val now = clock.now()
          drafts.supersedeFailedSwipes(last.id, now)
          emptyDraft(last.id, DraftKind.Continuation(last.shownSwipe, postfix), now, startsFrom)
        }
    }

  private suspend fun keptLeftoverDraft(reply: MessageEntity): DraftSettled? =
    drafts.forMessage(reply.id)?.let { leftover -> settling.settleUnfinished(leftover) }

  suspend fun save(draft: ReplyDraft, text: ReplyText) = database.writeTransaction {
    if (drafts.message(draft.messageId) != null) drafts.upsert(draft.entity(text, clock.now()))
  }

  suspend fun settle(draft: ReplyDraft, text: ReplyText, end: SwipeEnd, writes: AssemblyWrites): DraftSettled? =
    database.writeTransaction {
      val message = drafts.message(draft.messageId) ?: return@writeTransaction null
      assemblyWrites.commit(message.chatId, writes)
      settling.settle(draft.entity(text, clock.now()), end, draft.kind)
    }

  private suspend fun answersTheUser(reply: MessageEntity): Boolean =
    chats.hasEarlier(reply.chatId, MessageRole.User, reply.position)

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

private fun ReplyDraft.entity(arrived: ReplyText, now: Long): SwipeDraftEntity {
  val joined = withJoint(arrived)
  return SwipeDraftEntity(
    id,
    messageId,
    joined.text,
    joined.reasoning,
    updatedAt = now,
    continuesSwipe = (kind as? DraftKind.Continuation)?.swipeIndex,
  )
}
