package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface RegexScriptLinkRemoval {
  suspend fun inDeleteOfCharacter(characterId: Uuid)

  suspend fun inDeleteOfPreset(presetId: Uuid)
}
