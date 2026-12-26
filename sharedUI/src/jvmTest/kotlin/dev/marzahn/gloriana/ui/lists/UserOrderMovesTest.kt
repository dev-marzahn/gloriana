package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private infix fun Uuid.goes(to: Place): Pair<Uuid, Place> = this to to

@OptIn(ExperimentalCoroutinesApi::class)
class UserOrderMovesTest {
  private val a = Uuid.random()
  private val b = Uuid.random()
  private val c = Uuid.random()
  private val stored = MutableStateFlow(listOf(a, b, c))
  private val reordering = HeldReordering()

  private class HeldReordering : Reordering {
    val asked = mutableListOf<Pair<Uuid, Place>>()
    val answers = ArrayDeque<CompletableDeferred<MoveResult>>()

    override suspend fun move(id: Uuid, to: Place): MoveResult {
      asked += id to to
      return CompletableDeferred<MoveResult>().also(answers::addLast).await()
    }

    fun answer(result: MoveResult) = answers.removeFirst().complete(result)
  }

  private fun CoroutineScope.moves() = UserOrderMoves(this, reordering, stored) { it }

  private fun shown(vararg ids: Uuid) = StoredValue.Found(ids.toList())

  @Test
  fun theMovedOrderShowsAtOnceAndEachMoveNamesTheRowItGoesBefore() = runTest {
    val moves = backgroundScope.moves()

    moves.move(listOf(b, a, c), b, "B")
    moves.move(listOf(b, c, a), c, "C")
    runCurrent()

    assertEquals(shown(b, c, a), moves.arranged.first())
    assertEquals(listOf(b goes Place.Before(a)), reordering.asked)
    reordering.answer(MoveResult.Moved)
    runCurrent()
    assertEquals(listOf(b goes Place.Before(a), c goes Place.Before(a)), reordering.asked)
    assertEquals("B", moves.saved.value?.name)
  }

  @Test
  fun onceEveryMoveIsSavedTheNextStoredOrderShowsEvenFromAnotherWriter() = runTest {
    val moves = backgroundScope.moves()
    val arranged = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)

    moves.move(listOf(b, a, c), b, "B")
    runCurrent()
    reordering.answer(MoveResult.Moved)
    runCurrent()
    assertEquals(shown(b, a, c), arranged.value)

    stored.value = listOf(c, a, b)
    runCurrent()
    assertEquals(shown(c, a, b), arranged.value)
  }

  @Test
  fun theSavedOrderEndsTheOverlayWhetherTheListIsShownOnceTwiceOrNotAtAll() = runTest {
    val moves = backgroundScope.moves()

    moves.move(listOf(b, a, c), b, "B")
    runCurrent()
    reordering.answer(MoveResult.Moved)
    runCurrent()
    stored.value = listOf(c, a, b)
    runCurrent()

    val first = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)
    val second = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)
    runCurrent()
    assertEquals(shown(c, a, b), first.value)
    assertEquals(shown(c, a, b), second.value)
  }

  @Test
  fun theStoredRowsAreReadOnceHoweverOftenTheListIsShown() = runTest {
    var reads = 0
    val moves = UserOrderMoves(backgroundScope, reordering, stored.onStart { reads++ }) { it }

    val first = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)
    val second = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)
    runCurrent()

    assertEquals(shown(a, b, c), first.value)
    assertEquals(shown(a, b, c), second.value)
    assertEquals(1, reads)
  }

  @Test
  fun retryAfterAFailedReadReadsAgainAndSavedMovesStillEndAtTheStoredOrder() = runTest {
    var failing = true
    val readable = stored.onStart { if (failing) throw IOException("unreadable") }
    val moves = UserOrderMoves(backgroundScope, reordering, readable) { it }
    runCurrent()
    assertEquals(StoredValue.CouldNotLoad, moves.arranged.first())

    failing = false
    moves.retry()
    val arranged = moves.arranged.stateIn(backgroundScope, SharingStarted.Eagerly, StoredValue.Loading)
    runCurrent()
    assertEquals(shown(a, b, c), arranged.value)

    moves.move(listOf(b, a, c), b, "B")
    runCurrent()
    reordering.answer(MoveResult.Moved)
    stored.value = listOf(c, a, b)
    runCurrent()
    assertEquals(shown(c, a, b), arranged.value)
  }

  @Test
  fun aMoveToTheEndGoesLast() = runTest {
    val moves = backgroundScope.moves()

    moves.move(listOf(b, c, a), a, "A")
    runCurrent()

    assertEquals(listOf(a goes Place.Last), reordering.asked)
  }

  @Test
  fun aFailedMoveDropsTheWaitingOnesAndShowsTheStoredOrder() = runTest {
    val moves = backgroundScope.moves()

    moves.move(listOf(b, a, c), b, "B")
    moves.move(listOf(b, c, a), c, "C")
    runCurrent()
    reordering.answer(MoveResult.StorageFull)
    runCurrent()

    assertEquals(shown(a, b, c), moves.arranged.first())
    assertEquals(NotMoved("B", storageFull = true), moves.notMoved.value)
    assertEquals(1, reordering.asked.size)
  }

  @Test
  fun theNextMoveClearsTheNote() = runTest {
    val moves = backgroundScope.moves()

    moves.move(listOf(b, a, c), b, "B")
    runCurrent()
    reordering.answer(MoveResult.Failed)
    runCurrent()
    moves.move(listOf(b, a, c), b, "B")

    assertNull(moves.notMoved.value)
  }
}
