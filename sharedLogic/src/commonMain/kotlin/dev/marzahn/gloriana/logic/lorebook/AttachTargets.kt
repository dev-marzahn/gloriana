package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import kotlin.uuid.Uuid

internal class AttachTargets(
  private val characters: CharacterLookup,
  private val personas: PersonaLookup,
  private val chats: ChatLookup,
) {
  suspend fun exists(target: AttachTarget): Boolean = when (target) {
    is AttachTarget.Character -> characters.exists(target.id)
    is AttachTarget.Persona -> personas.exists(target.id)
    is AttachTarget.Chat -> chats.exists(target.id)
  }

  suspend fun ofChat(chatId: Uuid): List<AttachTarget> = chats.chat(chatId)?.let { chat ->
    listOf(AttachTarget.Chat(chat.id), AttachTarget.Persona(chat.personaId)) +
      chat.characterIds.map(AttachTarget::Character)
  }.orEmpty()
}
