package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.MessageActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class MessageEditing(
  private val state: MutableStateFlow<MessageWorkUi>,
  private val prompts: ChatPrompts,
  private val actions: MessageActions,
  private val scope: CoroutineScope,
  private val onSave: () -> Unit,
) {
  private var afterDiscard: (() -> Unit)? = null

  val losesEditsOnLeave: Boolean get() = state.value.editing?.changed == true

  fun reset() {
    afterDiscard = null
  }

  fun start(page: ChatPage, id: Uuid) {
    val message = page.messages.firstOrNull { it.id == id }?.takeUnless { it.beingWritten } ?: return
    state.update { it.copy(editing = MessageEdit(id, message.text, message.text, saving = false, empty = false)) }
  }

  fun on(intent: MessageIntent.Editing) {
    when (intent) {
      is MessageIntent.Typed -> state.update { it.copy(editing = it.editing?.copy(typed = intent.text)) }
      MessageIntent.SaveEdit -> save()
      MessageIntent.CancelEdit -> leaveEditThen {}
      MessageIntent.DiscardEdit -> {
        val then = afterDiscard
        afterDiscard = null
        prompts.ask.update { open -> open.takeUnless { it == ChatAsk.DiscardEdit } }
        close()
        then?.invoke()
      }
    }
  }

  fun leaveEditThen(go: () -> Unit) {
    val editing = state.value.editing
    when {
      editing == null -> go()
      editing.saving -> Unit
      !editing.changed -> {
        close()
        go()
      }
      else -> {
        afterDiscard = go
        prompts.ask.value = ChatAsk.DiscardEdit
      }
    }
  }

  fun keepEditing() {
    afterDiscard = null
    prompts.ask.update { open -> open.takeUnless { it == ChatAsk.DiscardEdit } }
  }

  private fun save() {
    val editing = state.value.editing?.takeUnless { it.saving } ?: return
    val text = editing.typed
    when {
      text.isBlank() -> state.update { it.copy(editing = editing.copy(empty = true)) }
      !editing.changed -> close()
      else -> {
        onSave()
        state.update { it.copy(editing = editing.copy(saving = true, empty = false)) }
        scope.launch {
          val result = actions.editMessage(editing.id, text)
          if (result.failed) {
            state.update { it.copy(editing = it.editing?.copy(saving = false)) }
            prompts.note.value = ChatNote.NotDone(MessageWrite.Edit(editing.id), result.storageFull)
          } else {
            close()
          }
        }
      }
    }
  }

  private fun close() = state.update { it.copy(editing = null) }
}
