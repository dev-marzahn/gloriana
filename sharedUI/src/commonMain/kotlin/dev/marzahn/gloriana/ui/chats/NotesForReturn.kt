package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

internal class NotesForReturn(private val prompts: ChatPrompts, private val composer: ShownComposer) {
  private val waiting = mutableMapOf<Uuid, ChatNote>()

  fun showOrKeep(chatId: Uuid, note: ChatNote) {
    if (composer.shows(chatId)) prompts.note.value = note else waiting[chatId] = note
  }

  fun shown(chatId: Uuid) {
    waiting.remove(chatId)?.let { prompts.note.value = it }
  }
}
