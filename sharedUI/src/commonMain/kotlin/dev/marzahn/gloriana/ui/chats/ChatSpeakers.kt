package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal class ChatSpeakers(private val characters: CharacterRepository, private val assets: AssetFiles) {
  fun of(chat: Chat): Flow<ChatSpeaker> {
    val id = chat.characterIds.firstOrNull() ?: return flowOf(ChatSpeaker.Deleted)
    return characters.storedCharacter(id).map { stored ->
      when (stored) {
        null -> ChatSpeaker.Deleted
        is StoredCharacter.Unreadable -> ChatSpeaker.Of(id, stored.name, avatarPath = null)
        is StoredCharacter.Readable -> stored.character.let {
          ChatSpeaker.Of(it.id, it.fields.name, it.avatar?.let(assets::pathOf))
        }
      }
    }
  }
}
