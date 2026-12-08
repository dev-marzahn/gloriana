package dev.marzahn.gloriana.ui.chats

class ChatsActions(
  val onPickCharacter: () -> Unit,
  val onOpen: (ChatRow) -> Unit,
  val onRetry: () -> Unit,
)
