package dev.marzahn.gloriana.ui.folders

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class LibrarySearchController<Query : Any, RawItem : Any, Item : Any>(
  private val queries: Flow<Query?>,
  scope: CoroutineScope,
  pagesOf: (Query) -> Flow<PagingData<RawItem>>,
  countOf: (Query) -> Flow<Int>,
  enrich: (Flow<PagingData<RawItem>>) -> Flow<PagingData<Item>>,
) {
  private val attempts = MutableStateFlow(0)

  val results: Flow<PagingData<Item>> = eachSearch(idle = PagingData.empty(), failed = ::failedPages) { query ->
    channelFlow { enrich(pagesOf(query).cachedIn(this)).collect(::send) }
  }.cachedIn(scope)

  val count: StateFlow<Int> = eachSearch(idle = 0, failed = { 0 }, countOf).stateIn(scope, WhileCollected, 0)

  fun retry() = attempts.update { it + 1 }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun <Shown> eachSearch(
    idle: Shown,
    failed: (Throwable) -> Shown,
    search: (Query) -> Flow<Shown>,
  ): Flow<Shown> = attempts.flatMapLatest {
    queries
      .flatMapLatest { query ->
        if (query == null) flowOf(idle) else search(query).catch { cause -> emit(failed(cause)) }
      }
      .catch { cause -> emit(failed(cause)) }
  }
}

private fun <Item : Any> failedPages(cause: Throwable): PagingData<Item> {
  val ended = LoadState.NotLoading(endOfPaginationReached = true)
  return PagingData.empty(LoadStates(refresh = LoadState.Error(cause), prepend = ended, append = ended))
}
