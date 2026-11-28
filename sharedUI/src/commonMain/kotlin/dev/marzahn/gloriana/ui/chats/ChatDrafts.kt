package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

class ChatDrafts {
  private val texts = MutableStateFlow<Map<Uuid, String>>(emptyMap())

  fun of(chatId: Uuid): Flow<String> = texts.map { it[chatId].orEmpty() }.distinctUntilChanged()

  fun current(chatId: Uuid): String = texts.value[chatId].orEmpty()

  fun write(chatId: Uuid, text: String) = texts.update { if (text.isEmpty()) it - chatId else it + (chatId to text) }
}
