package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.settings.ChatsOnDelete

sealed interface DeleteImpact {
  data object NoChats : DeleteImpact

  data class MovesChats(val chats: Int, val to: String) : DeleteImpact

  data class LeavesChats(val chats: Int) : DeleteImpact

  data object Unknown : DeleteImpact
}

suspend fun readDeleteImpact(read: suspend () -> ChatsOnDelete): DeleteImpact = readImpact {
  when (val onDelete = read()) {
    ChatsOnDelete.None -> DeleteImpact.NoChats
    is ChatsOnDelete.MoveTo -> DeleteImpact.MovesChats(onDelete.chats, to = onDelete.default)
    is ChatsOnDelete.NoOtherDefault -> chatsLeft(onDelete.chats)
  }
}

suspend fun readChatsLeftImpact(count: suspend () -> Int): DeleteImpact = readImpact { chatsLeft(count()) }

private suspend fun readImpact(read: suspend () -> DeleteImpact): DeleteImpact =
  failingAs(DeleteImpact.Unknown) { read() }

private fun chatsLeft(chats: Int): DeleteImpact =
  if (chats == 0) DeleteImpact.NoChats else DeleteImpact.LeavesChats(chats)
