package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.ui.state.StoredReads
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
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
  val listing: Flow<Listing<T>> = moves.readEachTime(ready) {
    combine(moves.arranged, default, work) { items, defaultId, rowWork -> Listing.Loaded(items, defaultId, rowWork) }
  }

  fun retry() = moves.retry()
}

fun <T> UserOrderMoves<T>.listing(work: Flow<Map<Uuid, ItemWork>>): Flow<Listing<T>> =
  readEachTime(ready = {}) {
    combine(arranged, work) { items, rowWork -> Listing.Loaded(items, defaultId = null, rowWork) }
  }

fun <T> listingReads(): StoredReads<Listing<T>, Listing<T>> =
  StoredReads.states(Listing.Loading, Listing.CouldNotLoad)

@OptIn(ExperimentalCoroutinesApi::class)
private fun <T> UserOrderMoves<T>.readEachTime(
  ready: suspend () -> Unit,
  loaded: () -> Flow<Listing.Loaded<T>>,
): Flow<Listing<T>> {
  val listings = listingReads<T>()
  return reads.flatMapLatest { attempt ->
    listings.follow(key = attempt) {
      flow {
        ready()
        emitAll(loaded())
      }
    }
  }
}

val <T> Listing<T>.loaded: List<T>? get() = (this as? Listing.Loaded)?.items

fun <T> Listing<T>.rowsAtWork(kind: StoredRows<T>, pageInDetail: Uuid?): List<RowAtWork<T>> =
  (this as? Listing.Loaded)?.let { kind.atWork(items, work, pageInDetail) }.orEmpty()
