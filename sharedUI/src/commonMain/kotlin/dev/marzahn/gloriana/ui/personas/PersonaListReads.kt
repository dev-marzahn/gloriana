package dev.marzahn.gloriana.ui.personas

import androidx.paging.map
import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaSearch
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.ui.folders.LibraryListSearch
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

class PersonaListReads(
  private val repository: PersonaRepository,
  private val lookup: PersonaLookup,
  private val shippedDefaults: ShippedDefaultsAtStart,
  private val assets: AssetFiles,
  personaSearch: PersonaSearch,
) {
  val count: Flow<Int> get() = repository.personaCount

  val search = LibraryListSearch<PersonaSort, PersonaSearchQuery, Persona, PersonaItem>(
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
    enrich = { pages, favouriteIds ->
      pages.combine(favouriteIds) { pagingData, ids -> pagingData.map { itemOf(it, it.id in ids) } }
    },
  )

  fun inFolder(folderId: Uuid?, sort: PersonaSort, favouriteIds: Flow<Set<Uuid>>): Flow<List<PersonaItem>> =
    combine(repository.personasInFolder(folderId, sort), favouriteIds) { rows, ids ->
      rows.map { itemOf(it, it.id in ids) }
    }

  fun reordering(openFolderId: () -> Uuid?) =
    Reordering { id, to -> repository.orderInFolder(openFolderId()).move(id, to) }

  fun listing(moves: UserOrderMoves<PersonaItem>, work: Flow<Map<Uuid, ItemWork>>) =
    DefaultedListing(moves, lookup.default(), work, shippedDefaults.written::await)

  private fun itemOf(persona: Persona, favourite: Boolean) = PersonaItem(
    persona = persona,
    avatarPath = persona.fields.avatar?.let(assets::pathOf),
    favourite = favourite,
  )
}
