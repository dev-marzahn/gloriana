package dev.marzahn.gloriana.logic.search.storage

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.recordingCause
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

private class ActiveSource<T : Any> {
  @Volatile
  var current: OffsetPagingSource<T>? = null
}

private class TableWatch(
  private val scope: CoroutineScope,
  private val changes: Flow<*>,
  private val onChange: () -> Unit,
) {
  private val starting = Mutex()
  private var watching = false

  suspend fun ensureStarted() = starting.withLock {
    if (!watching) {
      start()
      watching = true
    }
  }

  private suspend fun start() {
    val subscribed = CompletableDeferred<Unit>()
    scope.launch {
      changes
        .catch { cause -> if (!subscribed.completeExceptionally(cause)) throw cause }
        .collect { if (!subscribed.complete(Unit)) onChange() }
    }
    subscribed.await()
  }
}

internal class OffsetPagingSource<T : Any>(
  private val loadPage: suspend (limit: Int, offset: Int) -> List<T>,
) : PagingSource<Int, T>() {
  override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> =
    failingAs(recordingCause { LoadResult.Error(it) }) {
      when (params) {
        is LoadParams.Prepend -> loadPrepend(params.key, params.loadSize)
        is LoadParams.Refresh, is LoadParams.Append -> loadForward(
          offset = (params.key ?: 0).coerceAtLeast(0),
          requested = params.loadSize,
        )
      }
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
  val watch = TableWatch(this, invalidationTracker.createFlow(tables = tables, emitInitialState = true)) {
    active.current?.invalidate()
  }
  val pager = Pager(
    config = PagingConfig(pageSize = pageSize, enablePlaceholders = false),
    pagingSourceFactory = {
      OffsetPagingSource { limit, offset ->
        watch.ensureStarted()
        loadPage(limit, offset)
      }.also { active.current = it }
    },
  )
  pager.flow.collect { send(it) }
}
