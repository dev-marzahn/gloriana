package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import kotlin.uuid.Uuid

sealed interface CharacterSaveResult {
  data class Saved(val id: Uuid) : CharacterSaveResult

  data object NameMissing : CharacterSaveResult

  data object Gone : CharacterSaveResult

  data object StorageFull : CharacterSaveResult

  data object Failed : CharacterSaveResult
}

sealed interface AvatarPick {
  data class Picked(val avatar: AssetHash) : AvatarPick

  data object CantBeOpened : AvatarPick

  data object NotAnImage : AvatarPick

  data object StorageFull : AvatarPick

  data object Failed : AvatarPick
}
