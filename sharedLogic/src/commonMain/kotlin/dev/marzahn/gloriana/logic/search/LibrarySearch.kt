package dev.marzahn.gloriana.logic.search

import androidx.paging.PagingData
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.search.storage.SearchDao
import dev.marzahn.gloriana.logic.search.storage.pagedQuery
import dev.marzahn.gloriana.logic.search.storage.toSearchPlan
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest
import kotlin.uuid.Uuid

const val DEFAULT_SEARCH_PAGE_SIZE = 40

@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySearch internal constructor(
  private val database: GlorianaDatabase,
  private val dao: SearchDao,
) {
  fun characters(
    query: CharacterSearchQuery,
    pageSize: Int = DEFAULT_SEARCH_PAGE_SIZE,
  ): Flow<PagingData<CharacterSummary>> {
    val plan = query.toSearchPlan()
    return pagedQuery(
      invalidationTracker = database.invalidationTracker,
      tables = plan.pageTables,
      pageSize = pageSize,
    ) { limit, offset ->
      dao.characters(plan.pageQuery(limit, offset)).map { it.toSummary() }
    }
  }

  internal fun <T : Any> pagedPersonas(
    query: PersonaSearchQuery,
    pageSize: Int,
    hydrate: suspend (List<Uuid>) -> List<T>,
  ): Flow<PagingData<T>> {
    val plan = query.toSearchPlan()
    return pagedQuery(
      invalidationTracker = database.invalidationTracker,
      tables = plan.pageTables,
      pageSize = pageSize,
    ) { limit, offset ->
      val ids = dao.personaIds(plan.pageQuery(limit, offset))
      if (ids.isEmpty()) emptyList() else hydrate(ids)
    }
  }

  fun lorebooks(
    query: LorebookSearchQuery,
    pageSize: Int = DEFAULT_SEARCH_PAGE_SIZE,
  ): Flow<PagingData<LorebookItem>> {
    val plan = query.toSearchPlan()
    return pagedQuery(
      invalidationTracker = database.invalidationTracker,
      tables = plan.pageTables,
      pageSize = pageSize,
    ) { limit, offset ->
      dao.lorebooks(plan.pageQuery(limit, offset)).map { it.toItem() }
    }
  }

  fun characterCount(query: CharacterSearchQuery): Flow<Int> {
    val plan = query.toSearchPlan()
    return database.invalidationTracker
      .createFlow(*plan.countTables, emitInitialState = true)
      .mapLatest { dao.count(plan.countQuery()) }
  }

  fun personaCount(query: PersonaSearchQuery): Flow<Int> {
    val plan = query.toSearchPlan()
    return database.invalidationTracker
      .createFlow(*plan.countTables, emitInitialState = true)
      .mapLatest { dao.count(plan.countQuery()) }
  }

  fun lorebookCount(query: LorebookSearchQuery): Flow<Int> {
    val plan = query.toSearchPlan()
    return database.invalidationTracker
      .createFlow(*plan.countTables, emitInitialState = true)
      .mapLatest { dao.count(plan.countQuery()) }
  }
}
