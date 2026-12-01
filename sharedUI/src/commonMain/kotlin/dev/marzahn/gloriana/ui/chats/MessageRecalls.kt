package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.RecallUndo
import dev.marzahn.gloriana.logic.generation.MessageRemovals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private class HeldRecall(val chatId: Uuid, val undo: RecallUndo, val composerBefore: String, val composerPut: String?)

internal class MessageRecalls(
  private val state: MutableStateFlow<MessageWorkUi>,
  private val prompts: ChatPrompts,
  private val actions: MessageActions,
  private val removals: MessageRemovals,
  private val drafts: ChatDrafts,
  private val composer: ShownComposer,
  private val scope: CoroutineScope,
) {
  private var held: HeldRecall? = null

  fun recall(page: ChatPage, id: Uuid) {
    val chatId = page.chat.id
    val from = page.messages.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
    val box = RecallBox(count = page.messages.size - from, tookReply = page.writing)
    scope.launch {
      when (val result = removals.recall(chatId, id)) {
        is RecallResult.Recalled -> recalled(chatId, result.undo, box)
        RecallResult.Gone -> Unit
        RecallResult.StorageFull -> prompts.note.value = ChatNote.NotDone(MessageWrite.Recall(id), storageFull = true)
        RecallResult.Failed -> prompts.note.value = ChatNote.NotDone(MessageWrite.Recall(id), storageFull = false)
      }
    }
  }

  fun undo() {
    val recall = held ?: return
    prompts.note.update { note -> note.takeUnless { it is ChatNote.NotDone } }
    scope.launch {
      val result = actions.undoRecall(recall.undo)
      if (result.failed) {
        prompts.note.value = ChatNote.NotDone(MessageWrite.PutBack(recall.undo), result.storageFull)
        return@launch
      }
      if (result == MessageActionResult.Done) putComposerBack(recall)
      makeFinal()
    }
  }

  fun makeFinal() {
    held = null
    state.update { it.copy(recalled = null) }
  }

  private fun recalled(chatId: Uuid, undo: RecallUndo, box: RecallBox) {
    val put = undo.composerText
    held = HeldRecall(chatId, undo, drafts.current(chatId), put)
    if (put != null) {
      drafts.field(chatId).setTextAndPlaceCursorAtEnd(put)
      composer.focusIfShown(chatId)
    }
    state.update { it.copy(recalled = box) }
  }

  private fun putComposerBack(recall: HeldRecall) {
    val put = recall.composerPut ?: return
    val field = drafts.field(recall.chatId)
    if (drafts.current(recall.chatId) == put) field.setTextAndPlaceCursorAtEnd(recall.composerBefore)
  }
}
