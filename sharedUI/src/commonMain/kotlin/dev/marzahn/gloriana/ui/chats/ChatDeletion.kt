package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete_chat_done
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal class ChatDeletion(
  private val replies: ReplyWriter,
  private val prompts: ChatPrompts,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  var deletedHere: Uuid? = null
    private set

  fun ask() {
    prompts.ask.value = ChatAsk.ConfirmDelete(busy = false)
  }

  fun confirm(page: ChatPage) {
    if (prompts.ask.value != ChatAsk.ConfirmDelete(busy = false)) return
    prompts.ask.value = ChatAsk.ConfirmDelete(busy = true)
    delete(page)
  }

  fun retry(page: ChatPage) {
    if (prompts.note.value != ChatNote.NotDeleted) return
    prompts.note.value = null
    delete(page)
  }

  private fun delete(page: ChatPage) {
    scope.launch {
      val result = replies.delete(page.chat.id)
      prompts.ask.update { open -> open.takeUnless { it is ChatAsk.ConfirmDelete } }
      when (result) {
        ReplyDeleteResult.ReplyRunning -> prompts.note.value = ChatNote.NotDeleted
        is ReplyDeleteResult.Done -> deleted(page, result.result)
      }
    }
  }

  private suspend fun deleted(page: ChatPage, result: ChatDeleteResult) {
    when (result) {
      ChatDeleteResult.Deleted, ChatDeleteResult.Gone -> {
        deletedHere = page.chat.id
        messages.show(AppMessage(getString(Res.string.delete_chat_done, page.name)))
      }
      ChatDeleteResult.Failed -> prompts.note.value = ChatNote.NotDeleted
    }
  }
}
