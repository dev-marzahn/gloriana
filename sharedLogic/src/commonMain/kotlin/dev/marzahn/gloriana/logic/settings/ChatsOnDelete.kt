package dev.marzahn.gloriana.logic.settings

sealed interface ChatsOnDelete {
  data object None : ChatsOnDelete

  data class MoveTo(val chats: Int, val default: String) : ChatsOnDelete

  data class NoOtherDefault(val chats: Int) : ChatsOnDelete
}
