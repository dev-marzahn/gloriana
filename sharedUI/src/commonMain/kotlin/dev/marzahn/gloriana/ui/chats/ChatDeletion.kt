package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete_chat_done
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal class ChatDeletion(private val replies: ReplyWriter, private val shown: ShownChat) {
  var deletedHere: Uuid? = null
    private set

  fun ask() {
    shown.ask.value = ChatAsk.ConfirmDelete(busy = false)
  }

  fun confirm(page: ChatPage) {
    if (shown.ask.value != ChatAsk.ConfirmDelete(busy = false)) return
    shown.ask.value = ChatAsk.ConfirmDelete(busy = true)
    delete(page)
  }

  fun retry(page: ChatPage) {
    if (shown.note.value != ChatNote.NotDeleted) return
    shown.note.value = null
    delete(page)
  }

  private fun delete(page: ChatPage) {
    shown.scope.launch {
      val result = replies.delete(page.chat.id)
      shown.ask.update { open -> open.takeUnless { it is ChatAsk.ConfirmDelete } }
      when (result) {
        ReplyDeleteResult.ReplyRunning -> shown.note.value = ChatNote.NotDeleted
        is ReplyDeleteResult.Done -> deleted(page, result.result)
      }
    }
  }

  private suspend fun deleted(page: ChatPage, result: ChatDeleteResult) {
    when (result) {
      ChatDeleteResult.Deleted, ChatDeleteResult.Gone -> {
        deletedHere = page.chat.id
        shown.say(getString(Res.string.delete_chat_done, page.name))
      }
      ChatDeleteResult.Failed -> shown.note.value = ChatNote.NotDeleted
    }
  }
}
