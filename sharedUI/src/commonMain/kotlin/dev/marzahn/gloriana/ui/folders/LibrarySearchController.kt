package dev.marzahn.gloriana.ui.folders

import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.app.recordingCause
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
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

  fun retryWith(shownResults: LazyPagingItems<*>) {
    attempts.update { it + 1 }
    shownResults.retry()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun <Shown> eachSearch(
    idle: Shown,
    failed: (Exception) -> Shown,
    search: (Query) -> Flow<Shown>,
  ): Flow<Shown> = queries.flatMapLatest { query ->
    if (query == null) flowOf(idle) else search(query).failingUntilRetried(failed)
  }

  private fun <Shown> Flow<Shown>.failingUntilRetried(failed: (Exception) -> Shown): Flow<Shown> = flow {
    var runningAttempt = attempts.value
    val runs = retryWhen { cause, _ ->
      if (cause !is Exception || cause is CancellationException) return@retryWhen false
      emit(recordingCause(failed)(cause))
      runningAttempt = attempts.first { it != runningAttempt }
      true
    }
    emitAll(runs)
  }
}

private fun <Item : Any> failedPages(cause: Exception): PagingData<Item> {
  val ended = LoadState.NotLoading(endOfPaginationReached = true)
  return PagingData.empty(LoadStates(refresh = LoadState.Error(cause), prepend = ended, append = ended))
}
