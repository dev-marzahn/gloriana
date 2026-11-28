package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

class ChatsActions(
  val onPickCharacter: () -> Unit,
  val onOpen: (Uuid) -> Unit,
  val onRetry: () -> Unit,
)
