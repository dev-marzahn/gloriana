package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.viewModelScope
import androidx.paging.map
import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaSearch
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.ui.folders.HasLorebookFilter
import dev.marzahn.gloriana.ui.folders.LibraryListSearch
import dev.marzahn.gloriana.ui.folders.LibraryListSort
import dev.marzahn.gloriana.ui.folders.LibraryListStores
import dev.marzahn.gloriana.ui.folders.LibraryListTarget
import dev.marzahn.gloriana.ui.folders.LibraryListViewModel
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

data class PersonaItem(
  val persona: Persona,
  val avatarPath: String?,
  val favourite: Boolean = false,
) {
  val id: Uuid get() = persona.id
}

class PersonasViewModel(
  private val repository: PersonaRepository,
  private val commands: PersonaCommands,
  lookup: PersonaLookup,
  shippedDefaults: ShippedDefaultsAtStart,
  sessions: PersonaSessions,
  private val assets: AssetFiles,
  personaSearch: PersonaSearch,
  folderRepository: FolderRepository,
  tags: TagRepository,
  favourites: FavouriteRepository,
  sorts: LibrarySorts,
  messages: AppMessages,
) : LibraryListViewModel<PersonaItem, PersonaSort, PersonaSearchQuery, Persona>(
  target = LibraryListTarget(
    kind = LibraryItemKind.Persona,
    favouriteKind = FavouriteKind.Persona,
    totalItems = repository.personaCount,
  ),
  stores = LibraryListStores(folderRepository, tags, favourites, messages),
  sort = LibraryListSort(
    initial = PersonaSort.YourOrder,
    flow = sorts.sorts.map { it.personas }.distinctUntilChanged(),
    onSet = sorts::setPersonaSort,
    lorebookFilter = HasLorebookFilter(),
  ),
  search = LibraryListSearch(
    buildQuery = { filter, folderId ->
      PersonaSearchQuery(
        text = filter.searchText,
        includeTagIds = filter.includeTagIds,
        excludeTagIds = filter.excludeTagIds,
        folderId = folderId,
        favouritesOnly = filter.favouritesOnly,
        hasLorebook = filter.hasLorebook == true,
        sort = filter.sort,
      )
    },
    searchPage = personaSearch::personas,
    count = personaSearch::count,
    enrich = { pages, favIds ->
      pages.combine(favIds) { pagingData, ids ->
        pagingData.map { persona -> personaItemOf(persona, assets, persona.id in ids) }
      }
    },
  ),
) {
  val onStored: DefaultAndDelete = commands.onStored

  private val folderPersonas: Flow<List<PersonaItem>> = inCurrentFolder { folderId, currentSort ->
    combine(repository.personasInFolder(folderId, currentSort), favouriteIds) { rows, favIds ->
      rows.map { personaItemOf(it, assets, it.id in favIds) }
    }
  }

  val moves = UserOrderMoves(
    viewModelScope,
    Reordering { id, to -> repository.orderInFolder(folders.openFolderId.value).move(id, to) },
    folderPersonas,
    PersonaItem::id,
  )

  private val source =
    DefaultedListing(moves, lookup.default(), sessions.storedWork.rowWork, shippedDefaults.written::await)

  override val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  override val listing: StateFlow<Listing<PersonaItem>> =
    source.listing.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  override fun focused(delete: Deleted) = commands.deletions.handled(delete)

  override fun retry() = source.retry()
}

private fun personaItemOf(persona: Persona, assets: AssetFiles, favourite: Boolean) = PersonaItem(
  persona = persona,
  avatarPath = persona.fields.avatar?.let(assets::pathOf),
  favourite = favourite,
)
