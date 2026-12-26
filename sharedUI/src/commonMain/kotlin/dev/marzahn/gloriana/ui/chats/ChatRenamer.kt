package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRenameResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class ChatRenamer(private val chats: ChatRepository, private val shown: ShownChat) {
  fun on(page: ChatPage, intent: ChatIntent.Renaming) = when (intent) {
    ChatIntent.AskToRename -> shown.ask.value = ChatAsk.Rename()
    is ChatIntent.Rename -> rename(page.chat, intent.typed)
  }

  private fun rename(chat: Chat, typed: String) {
    val open = shown.ask.value as? ChatAsk.Rename
    val check = ChatTitle.check(typed)
    if (open == null || open.saving || check !is ChatTitleCheck.Valid) return
    if (check.title.text == chat.title) shown.ask.value = null else save(chat.id, check.title)
  }

  private fun save(chatId: Uuid, title: ChatTitle) {
    shown.ask.value = ChatAsk.Rename(saving = true)
    shown.scope.launch {
      val failure = chats.rename(chatId, title).failure()
      shown.ask.update { open ->
        if (open is ChatAsk.Rename) failure?.let { ChatAsk.Rename(failure = it) } else open
      }
    }
  }
}

private fun ChatRenameResult.failure(): RenameFailure? = when (this) {
  ChatRenameResult.Renamed, ChatRenameResult.ChatGone -> null
  ChatRenameResult.StorageFull -> RenameFailure.StorageFull
  ChatRenameResult.Failed -> RenameFailure.Failed
}
