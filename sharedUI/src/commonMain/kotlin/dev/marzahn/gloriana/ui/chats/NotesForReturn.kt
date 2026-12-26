package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

internal class NotesForReturn(private val shown: ShownChat) {
  private val waiting = mutableMapOf<Uuid, ChatNote>()

  fun showOrKeep(chatId: Uuid, note: ChatNote) {
    if (shown.shows(chatId)) shown.note.value = note else waiting[chatId] = note
  }

  fun onChatShown(chatId: Uuid) {
    waiting.remove(chatId)?.let { shown.note.value = it }
  }
}
