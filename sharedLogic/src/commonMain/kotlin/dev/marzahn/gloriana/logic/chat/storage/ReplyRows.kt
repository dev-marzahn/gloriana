package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.AssemblyWritesCommit
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal class ReplyRows(
  private val database: GlorianaDatabase,
  private val settling: DraftSettling,
  private val newRows: DraftRows,
  private val assemblyWrites: AssemblyWritesCommit,
  private val regexErrors: MessageRegexErrors,
) {
  private val chats = database.chatDao()
  private val drafts = database.swipeDraftDao()

  suspend fun startReply(
    chatId: Uuid,
    userText: String,
    speakingCharacterId: Uuid,
    writes: AssemblyWrites,
    userRegexErrors: List<FailedRegexScript>,
  ): ReplyDraft? {
    val turn = database.writeTransaction {
      if (!chats.exists(chatId)) return@writeTransaction null
      assemblyWrites.commit(chatId, writes)
      newRows.startTurn(chatId, userText, speakingCharacterId)
    } ?: return null
    regexErrors.record(chatId, turn.userMessageId, userRegexErrors)
    return turn.reply
  }

  suspend fun startRetry(chatId: Uuid, speakingCharacterId: Uuid): ReplyDraft? {
    val leftover = chats.lastMessage(chatId)
      ?.takeIf { it.role == MessageRole.Character }
      ?.let { drafts.forMessage(it.id) }
    return startAfter(leftover) { prepared ->
      val last = chats.lastMessage(chatId) ?: return@startAfter null
      when (last.role) {
        MessageRole.User -> last.takeUnless { it.hidden }
          ?.let { unanswered -> newRows.startReplyTo(unanswered, speakingCharacterId) }
        MessageRole.Character -> startSwipeOn(last, DraftKind.Reply, prepared)
      }
    }
  }

  suspend fun startSwipe(chatId: Uuid, messageId: Uuid): ReplyDraft? =
    startOnLastReply(chatId, messageId) { reply, prepared -> startSwipeOn(reply, DraftKind.Swipe, prepared) }

  suspend fun startContinue(chatId: Uuid, messageId: Uuid, postfix: ContinuePostfix): ReplyDraft? =
    startOnLastReply(chatId, messageId) { reply, prepared ->
      reply.takeIf { !it.hidden && staysOnceSettled(it, prepared) }
        ?.let { drafts.message(it.id) }
        ?.let { last -> drafts.swipe(last.id, last.shownSwipe) }
        ?.takeIf { it.text.isNotEmpty() }
        ?.let { continued -> newRows.startContinuation(continued, postfix) }
    }

  private suspend fun startSwipeOn(
    reply: MessageEntity,
    kind: DraftKind.NewSwipe,
    prepared: PreparedDraftRewrite?,
  ): ReplyDraft? =
    if (answersTheUser(reply) && staysOnceSettled(reply, prepared)) newRows.startSwipe(reply.id, kind) else null

  private suspend fun startOnLastReply(
    chatId: Uuid,
    messageId: Uuid,
    start: suspend (MessageEntity, PreparedDraftRewrite?) -> ReplyDraft?,
  ): ReplyDraft? = startAfter(drafts.forMessage(messageId)) { prepared ->
    chats.lastMessage(chatId)
      ?.takeIf { it.id == messageId && it.role == MessageRole.Character }
      ?.let { reply -> start(reply, prepared) }
  }

  private suspend fun startAfter(
    leftover: SwipeDraftEntity?,
    start: suspend (PreparedDraftRewrite?) -> ReplyDraft?,
  ): ReplyDraft? {
    val prepared = leftover?.let { settling.prepareUnfinished(it) }
    val draft = database.writeTransaction { start(prepared) }
    if (draft != null) settling.recordErrors(prepared)
    return draft
  }

  private suspend fun staysOnceSettled(reply: MessageEntity, prepared: PreparedDraftRewrite?): Boolean {
    val leftover = drafts.forMessage(reply.id) ?: return true
    val settled = settling.settleUnfinished(leftover, prepared?.takeIf { it.messageId == leftover.messageId })
    return settled.settled != DraftSettled.MessageRemoved
  }

  suspend fun save(draft: ReplyDraft, text: ReplyText) = database.writeTransaction {
    if (drafts.message(draft.messageId) != null) drafts.upsert(newRows.row(draft, text))
  }

  suspend fun settle(draft: ReplyDraft, text: ReplyText, end: SwipeEnd, writes: AssemblyWrites): SettledDraft? {
    val entity = newRows.row(draft, text)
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
}
