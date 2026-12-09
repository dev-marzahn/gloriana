package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.MessageReceiveTransform
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.ReceiveTransformResult
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal data class PreparedDraftRewrite(
  val chatId: Uuid,
  val messageId: Uuid,
  val expectedPrefix: ReplyText,
  val expectedAdded: ReplyText,
  val result: ReceiveTransformResult,
) {
  fun matches(prefix: ReplyText, added: ReplyText): Boolean = expectedPrefix == prefix && expectedAdded == added
}

internal data class SettledDraft(
  val settled: DraftSettled,
  val rewrites: RegexRewriteLog,
)

internal class DraftSettling(
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
  private val receiveTransform: MessageReceiveTransform,
  private val regexErrors: MessageRegexErrors,
) {
  suspend fun prepare(draft: SwipeDraftEntity, kind: DraftKind): PreparedDraftRewrite? =
    prepareDraft(draft, (kind as? DraftKind.Continuation)?.swipeIndex)

  suspend fun prepareUnfinished(leftover: SwipeDraftEntity): PreparedDraftRewrite? =
    prepareDraft(leftover, leftover.continuesSwipe)

  fun recordErrors(prepared: PreparedDraftRewrite?) {
    if (prepared != null) regexErrors.record(prepared.chatId, prepared.messageId, prepared.result.errors)
  }

  suspend fun settle(
    draft: SwipeDraftEntity,
    end: SwipeEnd,
    kind: DraftKind,
    prepared: PreparedDraftRewrite?,
  ): SettledDraft {
    drafts.delete(draft.id)
    return when (kind) {
      is DraftKind.Continuation -> extended(draft, end.state, kind.swipeIndex, prepared)
      is DraftKind.NewSwipe -> added(draft, end, shown = kind.shows(end.state), prepared)
    }
  }

  suspend fun settleUnfinished(leftover: SwipeDraftEntity, prepared: PreparedDraftRewrite?): SettledDraft {
    drafts.delete(leftover.id)
    val continued = leftover.continuesSwipe
      ?: return added(leftover, SwipeEnd.Unfinished, shown = true, prepared)
    return extended(leftover, SwipeState.Unfinished, continued, prepared)
  }

  private suspend fun prepareDraft(draft: SwipeDraftEntity, swipeIndex: Int?): PreparedDraftRewrite? {
    val message = if (draft.hasText) drafts.message(draft.messageId) else null
    val prefix = when {
      message == null -> null
      swipeIndex == null -> ReplyText.Empty
      else -> drafts.swipe(draft.messageId, swipeIndex)?.let { ReplyText(it.text, it.reasoning) }
    }
    return if (message == null || prefix == null) {
      null
    } else {
      val added = ReplyText(draft.text, draft.reasoning)
      val result = receiveTransform.transformReply(message.chatId, prefix, added)
      PreparedDraftRewrite(message.chatId, draft.messageId, prefix, added, result)
    }
  }

  private suspend fun added(
    draft: SwipeDraftEntity,
    end: SwipeEnd,
    shown: Boolean,
    prepared: PreparedDraftRewrite?,
  ): SettledDraft {
    val last = drafts.lastSwipeIndex(draft.messageId)
    val keptAsSwipe = draft.hasText || end is SwipeEnd.Failed
    val now = clock.now()
    return when {
      keptAsSwipe -> {
        val raw = ReplyText(draft.text, draft.reasoning)
        val matched = prepared?.takeIf { it.matches(ReplyText.Empty, raw) }
        val stored = matched?.result?.reply ?: raw
        val added = (last ?: -1) + 1
        chats.insert(
          SwipeEntity(draft.id, draft.messageId, added, stored.text, stored.reasoning, end.state, now, end.storedLogId),
        )
        faults.reached(ChatWritePoint.DraftSwipeWritten)
        if (shown) drafts.showSwipe(draft.messageId, added, now)
        settled(DraftSettled.SwipeAdded, matched)
      }
      last == null -> {
        drafts.tombstoneMessage(draft.messageId, now)
        drafts.deleteMessage(draft.messageId)
        settled(DraftSettled.MessageRemoved, null)
      }
      else -> settled(DraftSettled.PreviousSwipeKept, null)
    }
  }

  private suspend fun extended(
    draft: SwipeDraftEntity,
    state: SwipeState,
    swipeIndex: Int,
    prepared: PreparedDraftRewrite?,
  ): SettledDraft {
    val swipe = drafts.swipe(draft.messageId, swipeIndex)
    return when {
      swipe == null || state == SwipeState.Failed -> settled(DraftSettled.ContinuationDropped, null)
      !draft.hasText -> settled(DraftSettled.PreviousSwipeKept, null)
      else -> {
        val prefix = ReplyText(swipe.text, swipe.reasoning)
        val added = ReplyText(draft.text, draft.reasoning)
        val matched = prepared?.takeIf { it.matches(prefix, added) }
        val stored = matched?.result?.reply ?: (prefix + added)
        val now = clock.now()
        drafts.update(
          swipe.copy(
            text = stored.text,
            reasoning = stored.reasoning,
            state = state,
            failedLogId = null,
            updatedAt = clock.updatedAt(swipe.updatedAt, now),
          ),
        )
        drafts.showSwipe(draft.messageId, swipeIndex, now)
        settled(DraftSettled.SwipeExtended, matched)
      }
    }
  }

  private fun settled(outcome: DraftSettled, prepared: PreparedDraftRewrite?): SettledDraft = SettledDraft(
    outcome,
    prepared?.result?.let { RegexRewriteLog(it.rewrittenBy, it.errors) } ?: RegexRewriteLog.None,
  )
}

private val SwipeDraftEntity.hasText: Boolean get() = text.isNotEmpty() || reasoning.isNotEmpty()

internal enum class DraftSettled { SwipeAdded, SwipeExtended, MessageRemoved, PreviousSwipeKept, ContinuationDropped }
