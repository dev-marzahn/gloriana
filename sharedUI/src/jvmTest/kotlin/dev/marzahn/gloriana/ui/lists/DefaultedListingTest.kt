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

  private fun CoroutineScope.listing(rows: Flow<List<Uuid>> = stored, ready: suspend () -> Unit = {}) =
    DefaultedListing(UserOrderMoves(this, Reordering { _, _ -> MoveResult.Moved }, rows) { it }, defaultId, work, ready)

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
  fun retryAfterAFailedReadShowsTheStoredRows() = runTest {
    var failing = true
    val source = backgroundScope.listing(stored.onStart { if (failing) throw IOException("unreadable") })
    val shown = source.listing.stateIn(backgroundScope, SharingStarted.Eagerly, null)
    runCurrent()
    assertEquals(Listing.CouldNotLoad, shown.value)

    failing = false
    source.retry()
    runCurrent()
    assertEquals(Listing.Loaded(listOf(a, b), a), shown.value)
  }

  @Test
  fun aFailedReadIsLoggedOnceHoweverOftenTheListIsShownAgain() = runTest {
    RecordedFallbacks().use { fallbacks ->
      val source = backgroundScope.listing(flow { throw IOException("unreadable") })
      repeat(2) { source.listing.first { it == Listing.CouldNotLoad } }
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
