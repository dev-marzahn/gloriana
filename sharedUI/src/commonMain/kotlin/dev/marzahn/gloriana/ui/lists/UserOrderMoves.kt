package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

data class NotMoved(val name: String, val storageFull: Boolean)

data class SavedMove(val id: Uuid, val name: String, val serial: Int)

private class WaitingMove(val id: Uuid, val name: String, val to: Place)

private class UnsavedOrder(
  val order: List<Uuid>,
  val unsavedMoves: Int,
  val storedWhenAllSaved: List<Uuid>? = null,
) {
  fun withOneMore(order: List<Uuid>) = UnsavedOrder(order, unsavedMoves + 1)

  fun withOneSaved(stored: List<Uuid>?) =
    UnsavedOrder(order, unsavedMoves - 1, stored.takeIf { unsavedMoves == 1 })

  fun endsAt(stored: List<Uuid>): Boolean = unsavedMoves == 0 && stored != storedWhenAllSaved
}

class UserOrderMoves<T>(
  scope: CoroutineScope,
  private val reordering: Reordering,
  private val stored: Flow<List<T>>,
  private val id: (T) -> Uuid,
) {
  private val unsaved = MutableStateFlow<UnsavedOrder?>(null)
  private val waiting = Channel<WaitingMove>(Channel.UNLIMITED)
  private val readsStarted = MutableStateFlow(0)
  private val storedRows = MutableStateFlow<StoredValue<List<T>>>(StoredValue.Loading)
  private val notMovedState = MutableStateFlow<NotMoved?>(null)
  private val savedState = MutableStateFlow<SavedMove?>(null)

  val notMoved: StateFlow<NotMoved?> = notMovedState.asStateFlow()

  val saved: StateFlow<SavedMove?> = savedState.asStateFlow()

  val reads: StateFlow<Int> = readsStarted.asStateFlow()

  val arranged: Flow<StoredValue<List<T>>> = combine(storedRows, unsaved) { rows, wanted ->
    when (rows) {
      StoredValue.Loading, StoredValue.CouldNotLoad -> rows
      is StoredValue.Found -> StoredValue.Found(rows.value.arrangedBy(wanted))
    }
  }

  init {
    scope.launch { for (move in waiting) save(move) }
    scope.launch { readsStarted.collectLatest { readStored() } }
    scope.launch {
      storedRows.filterIsInstance<StoredValue.Found<List<T>>>().collect { rows ->
        val ids = rows.value.map(id)
        unsaved.update { it?.takeUnless { wanted -> wanted.endsAt(ids) } }
      }
    }
  }

  fun retry() {
    storedRows.value = StoredValue.Loading
    readsStarted.update { it + 1 }
  }

  private suspend fun readStored() {
    stored
      .map<List<T>, StoredValue<List<T>>> { StoredValue.Found(it) }
      .fallingBackTo(StoredValue.CouldNotLoad)
      .collect { storedRows.value = it }
  }

  private fun List<T>.arrangedBy(wanted: UnsavedOrder?): List<T> =
    wanted?.takeUnless { it.endsAt(map(id)) }?.let { inOrder(it.order, id) } ?: this

  private fun storedIds(): List<Uuid>? = (storedRows.value as? StoredValue.Found)?.value?.map(id)

  fun move(order: List<Uuid>, id: Uuid, name: String) {
    notMovedState.value = null
    unsaved.update { it?.withOneMore(order) ?: UnsavedOrder(order, unsavedMoves = 1) }
    val next = order.getOrNull(order.indexOf(id) + 1)
    waiting.trySend(WaitingMove(id, name, next?.let(Place::Before) ?: Place.Last))
  }

  fun dismiss() {
    notMovedState.value = null
  }

  private suspend fun save(move: WaitingMove) {
    when (val result = reordering.move(move.id, move.to)) {
      MoveResult.Moved -> saved(move)
      MoveResult.Gone, MoveResult.Failed, MoveResult.StorageFull -> notSaved(move, result)
    }
  }

  private fun saved(move: WaitingMove) {
    savedState.value = SavedMove(move.id, move.name, (savedState.value?.serial ?: 0) + 1)
    unsaved.update { it?.withOneSaved(storedIds()) }
  }

  private fun notSaved(move: WaitingMove, result: MoveResult) {
    do {
      val dropped = waiting.tryReceive().isSuccess
    } while (dropped)
    unsaved.value = null
    notMovedState.value = NotMoved(move.name, storageFull = result == MoveResult.StorageFull)
  }
}

private fun <T> List<T>.inOrder(order: List<Uuid>, id: (T) -> Uuid): List<T> {
  val byId = associateBy(id)
  val placed = order.mapNotNull(byId::get)
  val placedIds = placed.map(id).toSet()
  return placed + filterNot { id(it) in placedIds }
}
