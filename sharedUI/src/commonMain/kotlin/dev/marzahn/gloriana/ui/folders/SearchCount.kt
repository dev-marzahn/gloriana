package dev.marzahn.gloriana.ui.folders

import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class SearchCount<Query : Any>(
  queries: Flow<Query?>,
  scope: CoroutineScope,
  count: (Query) -> Flow<Int>,
) {
  private val reads = MutableStateFlow(0)

  @OptIn(ExperimentalCoroutinesApi::class)
  val matches: StateFlow<Int> = combine(queries, reads) { query, _ -> query }
    .flatMapLatest { query -> if (query == null) flowOf(0) else count(query).fallingBackTo(0) }
    .stateIn(scope, WhileCollected, 0)

  fun retryWith(results: LazyPagingItems<*>) {
    reads.update { it + 1 }
    results.retry()
  }
}
