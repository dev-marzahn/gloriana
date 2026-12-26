package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.search.PersonaSort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class SavedLibrarySorts(
  val characters: CharacterSort = CharacterSort.NewestFirst,
  val personas: PersonaSort = PersonaSort.YourOrder,
  val lorebooks: LorebookSort = LorebookSort.NewestFirst,
)

interface LibrarySortStore {
  fun read(): SavedLibrarySorts?

  fun record(sorts: SavedLibrarySorts)
}

class LibrarySorts(
  private val store: LibrarySortStore,
  private val scope: ApplicationScope,
  private val log: ProblemLog,
  private val storeAccess: CoroutineDispatcher = Dispatchers.IO,
) {
  private val state = MutableStateFlow(SavedLibrarySorts())
  private val edited = MutableStateFlow(false)

  val sorts: StateFlow<SavedLibrarySorts> = state.asStateFlow()

  init {
    scope.launch(storeAccess) {
      val saved = failingAs({ cause ->
        log.record("Could not read saved library sorts; using defaults", cause)
        null
      }) {
        store.read()
      }
      if (saved != null && edited.compareAndSet(false, true)) {
        state.value = saved
      }
    }
  }

  fun setCharacterSort(sort: CharacterSort) = update { it.copy(characters = sort) }

  fun setPersonaSort(sort: PersonaSort) = update { it.copy(personas = sort) }

  fun setLorebookSort(sort: LorebookSort) = update { it.copy(lorebooks = sort) }

  private fun update(change: (SavedLibrarySorts) -> SavedLibrarySorts) {
    edited.value = true
    var next: SavedLibrarySorts? = null
    state.update { current ->
      val updated = change(current)
      if (updated != current) next = updated
      updated
    }
    val toRecord = next ?: return
    scope.launch(storeAccess) {
      failingAs({ cause ->
        log.record("Could not save library sorts", cause)
      }) {
        store.record(toRecord)
      }
    }
  }
}
