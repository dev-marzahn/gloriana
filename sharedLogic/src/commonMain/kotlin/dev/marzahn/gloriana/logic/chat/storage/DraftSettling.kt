package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock

internal class DraftSettling(
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun settle(draft: SwipeDraftEntity, state: SwipeState, kind: DraftKind): DraftSettled {
    drafts.delete(draft.id)
    return when (kind) {
      is DraftKind.Continuation -> extended(draft, state, kind.swipeIndex)
      is DraftKind.NewSwipe -> added(draft, state, shown = kind.shows(state))
    }
  }

  suspend fun settleUnfinished(leftover: SwipeDraftEntity): DraftSettled {
    drafts.delete(leftover.id)
    val unfinished = SwipeState.Unfinished
    val continued = leftover.continuesSwipe ?: return added(leftover, unfinished, shown = true)
    return extended(leftover, unfinished, continued)
  }

  private suspend fun added(draft: SwipeDraftEntity, state: SwipeState, shown: Boolean): DraftSettled {
    val last = drafts.lastSwipeIndex(draft.messageId)
    val keptAsSwipe = draft.hasText || state == SwipeState.Failed
    val now = clock.now()
    return when {
      keptAsSwipe -> {
        val added = (last ?: -1) + 1
        chats.insert(SwipeEntity(draft.id, draft.messageId, added, draft.text, draft.reasoning, state, now))
        faults.reached(ChatWritePoint.DraftSwipeWritten)
        if (shown) drafts.showSwipe(draft.messageId, added, now)
        DraftSettled.SwipeAdded
      }
      last == null -> {
        drafts.tombstoneMessage(draft.messageId, now)
        drafts.deleteMessage(draft.messageId)
        DraftSettled.MessageRemoved
      }
      else -> DraftSettled.PreviousSwipeKept
    }
  }

  private suspend fun extended(draft: SwipeDraftEntity, state: SwipeState, swipeIndex: Int): DraftSettled {
    val swipe = drafts.swipe(draft.messageId, swipeIndex)
    return when {
      swipe == null || state == SwipeState.Failed -> DraftSettled.ContinuationDropped
      !draft.hasText -> DraftSettled.PreviousSwipeKept
      else -> {
        val now = clock.now()
        val grown = ReplyText(swipe.text, swipe.reasoning) continuedBy ReplyText(draft.text, draft.reasoning)
        drafts.update(
          swipe.copy(
            text = grown.text,
            reasoning = grown.reasoning,
            state = state,
            updatedAt = clock.updatedAt(swipe.updatedAt, now),
          ),
        )
        drafts.showSwipe(draft.messageId, swipeIndex, now)
        DraftSettled.SwipeExtended
      }
    }
  }
}

private val SwipeDraftEntity.hasText: Boolean get() = text.isNotEmpty() || reasoning.isNotEmpty()

internal enum class DraftSettled { SwipeAdded, SwipeExtended, MessageRemoved, PreviousSwipeKept, ContinuationDropped }
