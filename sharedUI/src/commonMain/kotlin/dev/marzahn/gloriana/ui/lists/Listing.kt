package dev.marzahn.gloriana.ui.lists

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlin.uuid.Uuid

sealed interface Listing<out T> {
  data object Loading : Listing<Nothing>

  data object CouldNotLoad : Listing<Nothing>

  data class Loaded<T>(
    val items: List<T>,
    val defaultId: Uuid?,
    val work: Map<Uuid, ItemWork> = emptyMap(),
  ) : Listing<T>
}

class DefaultedListing<T>(
  private val moves: UserOrderMoves<T>,
  default: Flow<Uuid?>,
  work: Flow<Map<Uuid, ItemWork>>,
  ready: suspend () -> Unit = {},
) {
  @OptIn(ExperimentalCoroutinesApi::class)
  val listing: Flow<Listing<T>> = moves.reads.flatMapLatest {
    flow {
      ready()
      emitAll(
        combine(moves.arranged, default, work) { items, defaultId, rowWork ->
          Listing.Loaded(items, defaultId, rowWork)
        },
      )
    }
      .onStart<Listing<T>> { emit(Listing.Loading) }
      .catch { emit(Listing.CouldNotLoad) }
  }

  fun retry() = moves.retry()
}

val <T> Listing<T>.loaded: List<T>? get() = (this as? Listing.Loaded)?.items

fun <T> Listing<T>.rowsAtWork(kind: StoredRows<T>, pageInDetail: Uuid?): List<RowAtWork<T>> =
  (this as? Listing.Loaded)?.let { kind.atWork(items, work, pageInDetail) }.orEmpty()
