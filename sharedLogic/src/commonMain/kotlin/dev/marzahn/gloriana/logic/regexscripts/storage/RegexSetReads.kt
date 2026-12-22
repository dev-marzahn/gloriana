package dev.marzahn.gloriana.logic.regexscripts.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class RegexSetReads internal constructor(
  private val dao: RegexSetDao,
) {
  fun observeNewestFirst(): Flow<List<ListedRegexSet>> =
    combine(dao.observeAllNewestFirst(), dao.observeChatCounts()) { rows, counts ->
      val countBySet = counts.associate { it.setId to it.chatCount }
      rows.map { row -> ListedRegexSet(row.toRegexSet(), countBySet[row.set.id] ?: 0) }
    }

  suspend fun idsNewestFirst(): List<Uuid> = dao.idsNewestFirst()

  fun observe(id: Uuid): Flow<RegexSet?> = dao.observe(id).map { it?.toRegexSet() }

  fun observeListed(id: Uuid): Flow<ListedRegexSet?> =
    combine(observe(id), dao.observeChatCount(id)) { set, chatCount -> set?.let { ListedRegexSet(it, chatCount) } }

  suspend fun chatCount(id: Uuid): Int = dao.chatCount(id)
}
