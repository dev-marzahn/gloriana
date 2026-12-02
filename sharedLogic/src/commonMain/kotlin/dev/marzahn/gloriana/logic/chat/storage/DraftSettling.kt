package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock

internal class DraftSettling(
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun settle(draft: SwipeDraftEntity, end: SwipeEnd, kind: DraftKind): DraftSettled {
    drafts.delete(draft.id)
    return when (kind) {
      is DraftKind.Continuation -> extended(draft, end.state, kind.swipeIndex)
      is DraftKind.NewSwipe -> added(draft, end, shown = kind.shows(end.state))
    }
  }

  suspend fun settleUnfinished(leftover: SwipeDraftEntity): DraftSettled {
    drafts.delete(leftover.id)
    val continued = leftover.continuesSwipe ?: return added(leftover, SwipeEnd.Unfinished, shown = true)
    return extended(leftover, SwipeState.Unfinished, continued)
  }

  private suspend fun added(draft: SwipeDraftEntity, end: SwipeEnd, shown: Boolean): DraftSettled {
    val last = drafts.lastSwipeIndex(draft.messageId)
    val keptAsSwipe = draft.hasText || end is SwipeEnd.Failed
    val now = clock.now()
    return when {
      keptAsSwipe -> {
        val added = (last ?: -1) + 1
        chats.insert(
          SwipeEntity(draft.id, draft.messageId, added, draft.text, draft.reasoning, end.state, now, end.storedLogId),
        )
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
        drafts.update(
          swipe.copy(
            text = swipe.text + draft.text,
            reasoning = swipe.reasoning + draft.reasoning,
            state = state,
            failedLogId = null,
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
