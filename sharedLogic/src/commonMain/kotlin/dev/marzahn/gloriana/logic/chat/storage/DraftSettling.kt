package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock

internal class DraftSettling(
  private val chats: ChatDao,
  private val drafts: SwipeDraftDao,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun settle(draft: SwipeDraftEntity, state: SwipeState): DraftSettled {
    drafts.delete(draft.id)
    val last = drafts.lastSwipeIndex(draft.messageId)
    val keptAsSwipe = draft.text.isNotEmpty() || draft.reasoning.isNotEmpty() || state == SwipeState.Failed
    val now = clock.now()
    return when {
      keptAsSwipe -> {
        val added = (last ?: -1) + 1
        chats.insert(SwipeEntity(draft.id, draft.messageId, added, draft.text, draft.reasoning, state, now))
        faults.reached(ChatWritePoint.DraftSwipeWritten)
        drafts.showSwipe(draft.messageId, added, now)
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
}

internal enum class DraftSettled { SwipeAdded, MessageRemoved, PreviousSwipeKept }
