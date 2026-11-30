package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRenameResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class ChatRenamer(
  private val chats: ChatRepository,
  private val prompts: ChatPrompts,
  private val scope: CoroutineScope,
) {
  fun on(page: ChatPage, intent: ChatIntent.Renaming) = when (intent) {
    ChatIntent.AskToRename -> prompts.ask.value = ChatAsk.Rename()
    is ChatIntent.Rename -> rename(page.chat, intent.typed)
  }

  private fun rename(chat: Chat, typed: String) {
    val open = prompts.ask.value as? ChatAsk.Rename
    val check = ChatTitle.check(typed)
    if (open == null || open.saving || check !is ChatTitleCheck.Valid) return
    if (check.title.text == chat.title) prompts.ask.value = null else save(chat.id, check.title)
  }

  private fun save(chatId: Uuid, title: ChatTitle) {
    prompts.ask.value = ChatAsk.Rename(saving = true)
    scope.launch {
      val failure = chats.rename(chatId, title).failure()
      prompts.ask.update { open ->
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
