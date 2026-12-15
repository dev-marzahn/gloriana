package dev.marzahn.gloriana.logic.search.storage

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

private class ActiveSource<T : Any> {
  @Volatile
  var current: OffsetPagingSource<T>? = null
}

internal class OffsetPagingSource<T : Any>(
  private val loadPage: suspend (limit: Int, offset: Int) -> List<T>,
) : PagingSource<Int, T>() {
  override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> = when (params) {
    is LoadParams.Prepend -> loadPrepend(params.key, params.loadSize)
    is LoadParams.Refresh, is LoadParams.Append -> loadForward(
      offset = (params.key ?: 0).coerceAtLeast(0),
      requested = params.loadSize,
    )
  }

  private suspend fun loadForward(offset: Int, requested: Int): LoadResult.Page<Int, T> {
    val fetched = loadPage(requested + 1, offset)
    val hasMore = fetched.size > requested
    val items = if (hasMore) fetched.subList(0, requested) else fetched
    val prevKey = if (offset == 0) null else offset
    val nextKey = if (hasMore) offset + items.size else null
    return LoadResult.Page(data = items, prevKey = prevKey, nextKey = nextKey)
  }

  private suspend fun loadPrepend(endExclusive: Int, loadSize: Int): LoadResult.Page<Int, T> {
    val limit = minOf(endExclusive, loadSize).coerceAtLeast(0)
    if (limit == 0) return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
    val offset = endExclusive - limit
    val items = loadPage(limit, offset)
    val prevKey = if (offset == 0) null else offset
    val nextKey = if (items.isEmpty()) null else offset + items.size
    return LoadResult.Page(data = items, prevKey = prevKey, nextKey = nextKey)
  }

  override fun getRefreshKey(state: PagingState<Int, T>): Int? =
    state.anchorPosition?.let { anchor ->
      state.closestPageToPosition(anchor)?.let { page ->
        page.prevKey ?: 0
      }
    }
}

internal fun <T : Any> pagedQuery(
  invalidationTracker: InvalidationTracker,
  tables: Array<String>,
  pageSize: Int,
  loadPage: suspend (limit: Int, offset: Int) -> List<T>,
): Flow<PagingData<T>> = channelFlow {
  val active = ActiveSource<T>()
  val subscribed = CompletableDeferred<Unit>()
  launch {
    invalidationTracker.createFlow(*tables, emitInitialState = true).collect {
      if (subscribed.complete(Unit)) return@collect
      active.current?.invalidate()
    }
  }
  subscribed.await()
  val pager = Pager(
    config = PagingConfig(pageSize = pageSize, enablePlaceholders = false),
    pagingSourceFactory = {
      OffsetPagingSource(loadPage).also { active.current = it }
    },
  )
  pager.flow.collect { send(it) }
}
