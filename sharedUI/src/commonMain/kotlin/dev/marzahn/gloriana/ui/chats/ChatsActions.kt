package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

class ChatsActions(
  val onPickCharacter: () -> Unit,
  val onOpen: (ChatRow) -> Unit,
  val onRetry: () -> Unit,
  val search: ChatSearchActions,
)

class ChatSearchActions(
  val onSearchChange: (String) -> Unit,
  val onOpenCharacterFilter: () -> Unit,
  val onSelectCharacter: (Uuid?) -> Unit,
  val onRetrySearch: () -> Unit,
) {
  fun clearCharacter() = onSelectCharacter(null)
}
