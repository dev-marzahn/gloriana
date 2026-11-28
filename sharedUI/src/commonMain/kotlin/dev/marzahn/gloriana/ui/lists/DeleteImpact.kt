package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.app.failingAs

sealed interface DeleteImpact {
  data object NoChats : DeleteImpact

  data class MovesChats(val chats: Int, val movingTo: String?) : DeleteImpact

  data object Unknown : DeleteImpact
}

suspend fun readDeleteImpact(
  chatsUsing: suspend () -> Int,
  whenUsed: suspend (chats: Int) -> DeleteImpact,
): DeleteImpact =
  readDeleteImpact(chatsUsing, chats = { it }, whenUsed)

suspend fun <Read> readDeleteImpact(
  read: suspend () -> Read,
  chats: (Read) -> Int,
  whenUsed: suspend (Read) -> DeleteImpact,
): DeleteImpact =
  failingAs(DeleteImpact.Unknown) {
    val onDelete = read()
    when (chats(onDelete)) {
      0 -> DeleteImpact.NoChats
      else -> whenUsed(onDelete)
    }
  }
