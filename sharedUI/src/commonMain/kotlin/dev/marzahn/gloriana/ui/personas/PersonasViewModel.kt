package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.ui.folders.HasLorebookFilter
import dev.marzahn.gloriana.ui.folders.LibraryListSort
import dev.marzahn.gloriana.ui.folders.LibraryListTarget
import dev.marzahn.gloriana.ui.folders.LibraryListViewModel
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

data class PersonaItem(
  val persona: Persona,
  val avatarPath: String?,
  val favourite: Boolean = false,
) {
  val id: Uuid get() = persona.id
}

class PersonasViewModel(
  private val personas: PersonaListReads,
  private val commands: PersonaCommands,
  sessions: PersonaSessions,
  organiser: LibraryOrganiser,
  sorts: LibrarySorts,
) : LibraryListViewModel<PersonaItem, PersonaSort, PersonaSearchQuery, Persona>(
  target = LibraryListTarget(
    kind = LibraryItemKind.Persona,
    favouriteKind = FavouriteKind.Persona,
    totalItems = personas.count,
  ),
  organiser = organiser,
  sort = LibraryListSort(
    initial = PersonaSort.YourOrder,
    flow = sorts.sorts.map { it.personas }.distinctUntilChanged(),
    onSet = sorts::setPersonaSort,
    lorebookFilter = HasLorebookFilter(),
  ),
  search = personas.search,
) {
  val onStored: DefaultAndDelete = commands.onStored

  val moves = UserOrderMoves(
    viewModelScope,
    personas.reordering { folders.openFolderId.value },
    inCurrentFolder { folderId, currentSort -> personas.inFolder(folderId, currentSort, favouriteIds) },
    PersonaItem::id,
  )

  private val source = personas.listing(moves, sessions.storedWork.rowWork)

  override val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  override val listing: StateFlow<Listing<PersonaItem>> = source.listing.withFolders()

  override fun focused(delete: Deleted) = commands.deletions.handled(delete)

  override fun retryItems() = source.retry()
}
