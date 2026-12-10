package dev.marzahn.gloriana.logic.characters

import kotlin.uuid.Uuid

sealed interface CharacterSaveResult {
  data class Saved(val id: Uuid) : CharacterSaveResult

  data object NameMissing : CharacterSaveResult

  data object Gone : CharacterSaveResult

  data object StorageFull : CharacterSaveResult

  data object Failed : CharacterSaveResult
}
