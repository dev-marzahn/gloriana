package dev.marzahn.gloriana.ui.lists

import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Reordering
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultedListingTest {
  private val a = Uuid.random()
  private val b = Uuid.random()
  private val stored = MutableStateFlow(listOf(a, b))
  private val defaultId = MutableStateFlow<Uuid?>(a)
  private val work = MutableStateFlow<Map<Uuid, ItemWork>>(emptyMap())

  private fun CoroutineScope.moves(rows: Flow<List<Uuid>> = stored) =
    UserOrderMoves(this, Reordering { _, _ -> MoveResult.Moved }, rows) { it }

  private fun CoroutineScope.listing(rows: Flow<List<Uuid>> = stored, ready: suspend () -> Unit = {}) =
    DefaultedListing(moves(rows), defaultId, work, ready)

  @Test
  fun theListStaysLoadingUntilItIsReadySoAnEmptyListNeverFlashes() = runTest {
    stored.value = emptyList()
    val ready = CompletableDeferred<Unit>()
    val source = backgroundScope.listing { ready.await() }
    val shown = source.listing.stateIn(backgroundScope, SharingStarted.Eagerly, null)
    runCurrent()
    assertEquals(Listing.Loading, shown.value)

    stored.value = listOf(a)
    ready.complete(Unit)
    runCurrent()
    assertEquals(Listing.Loaded(listOf(a), a), shown.value)
  }

  @Test
  fun aListWithoutADefaultGoesFromItsLastRowsToTheNewOnesWhenShownAgain() = runTest {
    val listing = backgroundScope.moves().listing(work)
    val first = mutableListOf<Listing<Uuid>>()
    val firstShowing = backgroundScope.launch { listing.toList(first) }
    runCurrent()
    assertEquals(listOf(Listing.Loading, Listing.Loaded(listOf(a, b), defaultId = null)), first)
    firstShowing.cancel()
    stored.value = listOf(b)
    runCurrent()

    val again = mutableListOf<Listing<Uuid>>()
    backgroundScope.launch { listing.toList(again) }
    runCurrent()

    assertEquals<List<Listing<Uuid>>>(listOf(listOf(a, b), listOf(b)).map { Listing.Loaded(it, null) }, again)
  }

  @Test
  fun retryAfterAFailedReadShowsLoadingAndThenTheStoredRows() = runTest {
    var failing = true
    val source = backgroundScope.listing(stored.onStart { if (failing) throw IOException("unreadable") })
    val shown = mutableListOf<Listing<Uuid>>()
    backgroundScope.launch { source.listing.toList(shown) }
    runCurrent()
    assertEquals<List<Listing<Uuid>>>(listOf(Listing.Loading, Listing.CouldNotLoad), shown)

    shown.clear()
    failing = false
    source.retry()
    runCurrent()
    assertEquals(listOf(Listing.Loading, Listing.Loaded(listOf(a, b), a)), shown)
  }

  @Test
  fun aFailedReadIsLoggedOnceHoweverOftenTheListIsShownAgain() = runTest {
    RecordedFallbacks().use { fallbacks ->
      val source = backgroundScope.listing(flow { throw IOException("unreadable") })
      repeat(2) { source.listing.first { shown -> shown == Listing.CouldNotLoad } }
      assertEquals(1, fallbacks.entries.size)
    }
  }

  @Test
  fun retryAfterTheListWasNotReadyShowsTheStoredRows() = runTest {
    var failing = true
    val source = backgroundScope.listing { if (failing) throw IOException("not ready") }
    val shown = source.listing.stateIn(backgroundScope, SharingStarted.Eagerly, null)
    runCurrent()
    assertEquals(Listing.CouldNotLoad, shown.value)

    failing = false
    source.retry()
    runCurrent()
    assertEquals(Listing.Loaded(listOf(a, b), a), shown.value)
  }
}
