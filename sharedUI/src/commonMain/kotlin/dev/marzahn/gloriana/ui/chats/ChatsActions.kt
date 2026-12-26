package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.components.FilterChipPicker
import kotlin.uuid.Uuid

class ChatsActions(
  val onPickCharacter: () -> Unit,
  val onOpen: (ChatRow) -> Unit,
  val onRetry: () -> Unit,
  val search: ChatSearchActions,
)

class ChatSearchActions(
  val onSearchChange: (String) -> Unit,
  val characterPicker: FilterChipPicker,
  val onSelectCharacter: (Uuid?) -> Unit,
  val onRetrySearch: () -> Unit,
) {
  fun clearCharacter() = onSelectCharacter(null)
}
