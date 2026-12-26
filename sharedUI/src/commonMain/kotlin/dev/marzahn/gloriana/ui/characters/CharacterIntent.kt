package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.state.ListChange

sealed interface CharacterIntent {
  sealed interface OnPage : CharacterIntent

  class ChangeTags(val change: ListChange<String>) : OnPage

  data class PickAvatar(val file: PickedFile) : OnPage

  data class Save(val from: LibraryPageFrom) : OnPage

  data object ToggleFavourite : OnPage

  data object AskToDelete : CharacterIntent

  data object Retry : CharacterIntent

  data object ReloadUnreadPage : CharacterIntent
}

enum class CharacterSheet { Export, Avatar, MoveToFolder }
