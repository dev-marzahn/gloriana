package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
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
  private val regexErrors: MessageRegexErrors,
) {
  suspend fun startReply(
    chatId: Uuid,
    userText: String,
    speakingCharacterId: Uuid,
    writes: AssemblyWrites,
    userRegexErrors: List<FailedRegexScript>,
  ): ReplyDraft? {
    var userMessageId: Uuid? = null
    val draft = database.writeTransaction {
      if (!chats.exists(chatId)) return@writeTransaction null
      assemblyWrites.commit(chatId, writes)
      val next = (chats.lastMessage(chatId)?.position ?: -1) + 1
      val now = clock.now()
      val userMessage = message(chatId, next, MessageRole.User, speakingCharacterId = null, now)
      userMessageId = userMessage.id
      chats.insert(userMessage)
      chats.insert(
        SwipeEntity(ids.newId(), userMessage.id, 0, userText, "", SwipeState.Complete, now, failedLogId = null),
      )
      newReply(chatId, next + 1, speakingCharacterId, now)
    }
    if (draft != null) userMessageId?.let { regexErrors.record(chatId, it, userRegexErrors) }
    return draft
  }

  suspend fun startRetry(chatId: Uuid, speakingCharacterId: Uuid): ReplyDraft? {
    val preparedLeftover = chats.lastMessage(chatId)
      ?.takeIf { it.role == MessageRole.Character }
      ?.let { drafts.forMessage(it.id) }
      ?.let { settling.prepareUnfinished(it) }
    val draft = database.writeTransaction {
      val last = chats.lastMessage(chatId) ?: return@writeTransaction null
      when (last.role) {
        MessageRole.User -> last.takeUnless { it.hidden }
          ?.let { unanswered -> newReply(chatId, unanswered.position + 1, speakingCharacterId, clock.now()) }
        MessageRole.Character -> last
          .takeIf { reply ->
            answersTheUser(reply) && keptLeftoverDraft(reply, preparedLeftover) != DraftSettled.MessageRemoved
          }
          ?.let { reply -> emptyDraft(reply.id, DraftKind.Reply, clock.now()) }
      }
    }
    if (draft != null) settling.recordErrors(preparedLeftover)
    return draft
  }

  private suspend fun newReply(chatId: Uuid, position: Long, speakingCharacterId: Uuid, now: Long): ReplyDraft {
    val reply = message(chatId, position, MessageRole.Character, speakingCharacterId, now)
    chats.insert(reply)
    return emptyDraft(reply.id, DraftKind.Reply, now)
  }

  suspend fun startSwipe(chatId: Uuid, messageId: Uuid): ReplyDraft? {
    val preparedLeftover = drafts.forMessage(messageId)?.let { settling.prepareUnfinished(it) }
    val draft = database.writeTransaction {
      chats.lastMessage(chatId)
        ?.takeIf { reply -> reply.id == messageId && reply.role == MessageRole.Character && answersTheUser(reply) }
        ?.takeIf { reply -> keptLeftoverDraft(reply, preparedLeftover) != DraftSettled.MessageRemoved }
        ?.let { reply -> emptyDraft(reply.id, DraftKind.Swipe, clock.now()) }
    }
    if (draft != null) settling.recordErrors(preparedLeftover)
    return draft
  }

  suspend fun startContinue(chatId: Uuid, messageId: Uuid, postfix: ContinuePostfix): ReplyDraft? {
    val preparedLeftover = drafts.forMessage(messageId)?.let { settling.prepareUnfinished(it) }
    val draft = database.writeTransaction {
      val last = chats.lastMessage(chatId)
        ?.takeIf { it.id == messageId && it.role == MessageRole.Character && !it.hidden }
        ?.takeIf { keptLeftoverDraft(it, preparedLeftover) != DraftSettled.MessageRemoved }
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
    if (draft != null) settling.recordErrors(preparedLeftover)
    return draft
  }

  private suspend fun keptLeftoverDraft(reply: MessageEntity, prepared: PreparedDraftRewrite?): DraftSettled? =
    drafts.forMessage(reply.id)?.let { leftover ->
      settling.settleUnfinished(leftover, prepared?.takeIf { it.messageId == leftover.messageId }).settled
    }

  suspend fun save(draft: ReplyDraft, text: ReplyText) = database.writeTransaction {
    if (drafts.message(draft.messageId) != null) drafts.upsert(draft.entity(text, clock.now()))
  }

  suspend fun settle(draft: ReplyDraft, text: ReplyText, end: SwipeEnd, writes: AssemblyWrites): SettledDraft? {
    val entity = draft.entity(text, clock.now())
    val prepared = if (end is SwipeEnd.Failed) null else settling.prepare(entity, draft.kind)
    val settled = database.writeTransaction {
      val message = drafts.message(draft.messageId) ?: return@writeTransaction null
      assemblyWrites.commit(message.chatId, writes)
      settling.settle(entity, end, draft.kind, prepared)
    }
    if (settled != null) settling.recordErrors(prepared)
    return settled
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

private fun ReplyDraft.entity(text: ReplyText, now: Long) = SwipeDraftEntity(
  id = id,
  messageId = messageId,
  text = withJoint(text).text,
  reasoning = text.reasoning,
  updatedAt = now,
  continuesSwipe = (kind as? DraftKind.Continuation)?.swipeIndex,
)
