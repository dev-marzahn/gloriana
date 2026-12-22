package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

internal class FilterCharacter(val id: Uuid, val name: String, val creator: String, val avatarPath: String?)

internal sealed interface FilterCharacters {
  data object Reading : FilterCharacters

  data class Read(val characters: List<FilterCharacter>) : FilterCharacters

  data object CouldNotRead : FilterCharacters
}

internal class FilterCharactersViewModel(repository: CharacterRepository, assets: AssetFiles) : ViewModel() {
  val characters: StateFlow<FilterCharacters> = repository.characters()
    .map<_, FilterCharacters> { summaries ->
      FilterCharacters.Read(
        summaries.map { FilterCharacter(it.id, it.name, it.creator, it.avatar?.let(assets::pathOf)) },
      )
    }
    .fallingBackTo(FilterCharacters.CouldNotRead)
    .stateIn(viewModelScope, WhileCollected, FilterCharacters.Reading)
}
