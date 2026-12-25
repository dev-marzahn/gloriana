package dev.marzahn.gloriana.ui.chats

fun testChatsActions(onOpen: (ChatRow) -> Unit = {}): ChatsActions =
  ChatsActions(onPickCharacter = {}, onOpen = onOpen, onRetry = {}, search = ChatSearchActions({}, {}, {}, {}))
