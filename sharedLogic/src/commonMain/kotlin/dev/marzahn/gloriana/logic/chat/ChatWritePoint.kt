package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.debug.FaultPoint

enum class ChatWritePoint : FaultPoint {
  StartChatRowWritten,
  StartGreetingWritten,
  DraftSwipeWritten,
  DeleteMessagesRemoved,
  DeleteCommitted,
  SettingWritten,
  TitleWritten,
  MessageEdited,
  SwipeShown,
  HiddenWritten,
  MessageSwipesRemoved,
  RecalledMessagesWritten,
  ForkMessagesWritten,
  ImportChatWritten,
  ;

  override val key: String
    get() = "chats.$name"
}
