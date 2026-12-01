package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface LorebookLinkRemoval {
  suspend fun inDeleteOfCharacter(characterId: Uuid)

  suspend fun inDeleteOfPersona(personaId: Uuid)

  suspend fun inDeleteOfChat(chatId: Uuid)
}
