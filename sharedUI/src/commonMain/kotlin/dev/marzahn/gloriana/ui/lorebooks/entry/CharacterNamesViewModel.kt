package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal sealed interface CharacterNames {
  data object Reading : CharacterNames

  data class Read(val names: List<String>) : CharacterNames

  data object CouldNotRead : CharacterNames
}

internal class CharacterNamesViewModel(repository: CharacterRepository) : ViewModel() {
  val names: StateFlow<CharacterNames> = repository.characters()
    .map<_, CharacterNames> { characters ->
      CharacterNames.Read(characters.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().sorted())
    }
    .catch { emit(CharacterNames.CouldNotRead) }
    .stateIn(viewModelScope, WhileCollected, CharacterNames.Reading)
}
