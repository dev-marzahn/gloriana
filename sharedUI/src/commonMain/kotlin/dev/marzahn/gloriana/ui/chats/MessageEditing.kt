package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.MessageActions
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class MessageEditing(private val shown: ShownChat, private val actions: MessageActions) {
  private val state = shown.work
  private var afterDiscard: (() -> Unit)? = null

  val losesEditsOnLeave: Boolean get() = state.value.editing?.changed == true

  fun reset() {
    afterDiscard = null
  }

  fun start(page: ChatPage, id: Uuid) {
    val message = page.messages.firstOrNull { it.id == id }?.takeUnless { it.beingWritten } ?: return
    state.update { it.copy(editing = MessageEdit(id, message.text, message.text, saving = false, empty = false)) }
  }

  fun on(intent: MessageIntent.Editing, onSave: () -> Unit) {
    when (intent) {
      is MessageIntent.Typed -> state.update { it.copy(editing = it.editing?.copy(typed = intent.text)) }
      MessageIntent.SaveEdit -> save(onSave)
      MessageIntent.CancelEdit -> leaveEditThen {}
      MessageIntent.DiscardEdit -> {
        val then = afterDiscard
        afterDiscard = null
        shown.ask.update { open -> open.takeUnless { it == ChatAsk.DiscardEdit } }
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
        shown.ask.value = ChatAsk.DiscardEdit
      }
    }
  }

  fun keepEditing() {
    afterDiscard = null
    shown.ask.update { open -> open.takeUnless { it == ChatAsk.DiscardEdit } }
  }

  private fun save(onSave: () -> Unit) {
    val editing = state.value.editing?.takeUnless { it.saving } ?: return
    val text = editing.typed
    when {
      text.isBlank() -> state.update { it.copy(editing = editing.copy(empty = true)) }
      !editing.changed -> close()
      else -> {
        onSave()
        state.update { it.copy(editing = editing.copy(saving = true, empty = false)) }
        shown.scope.launch {
          val result = actions.editMessage(editing.id, text)
          if (result.failed) {
            state.update { it.copy(editing = it.editing?.copy(saving = false)) }
            shown.noteNotDone(MessageWrite.Edit(editing.id), result.storageFull)
          } else {
            close()
          }
        }
      }
    }
  }

  private fun close() = state.update { it.copy(editing = null) }
}
