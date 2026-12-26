package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.components.FilterChipPicker

fun testChatsActions(onOpen: (ChatRow) -> Unit = {}): ChatsActions = ChatsActions(
  onPickCharacter = {},
  onOpen = onOpen,
  onRetry = {},
  search = ChatSearchActions(
    onSearchChange = {},
    characterPicker = FilterChipPicker(open = false) {},
    onSelectCharacter = {},
    onRetrySearch = {},
  ),
)
