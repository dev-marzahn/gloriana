package dev.marzahn.gloriana.logic.personas

import androidx.paging.PagingData
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import dev.marzahn.gloriana.logic.search.DEFAULT_SEARCH_PAGE_SIZE
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.logic.search.PersonaSearchQuery
import kotlinx.coroutines.flow.Flow

class PersonaSearch internal constructor(
  private val librarySearch: LibrarySearch,
  private val dao: PersonaDao,
) {
  fun personas(
    query: PersonaSearchQuery,
    pageSize: Int = DEFAULT_SEARCH_PAGE_SIZE,
  ): Flow<PagingData<Persona>> = librarySearch.pagedPersonas(query, pageSize) { ids ->
    val byId = dao.byIds(ids).associateBy { it.id }
    ids.mapNotNull { byId[it]?.persona }
  }

  fun count(query: PersonaSearchQuery): Flow<Int> = librarySearch.personaCount(query)
}
