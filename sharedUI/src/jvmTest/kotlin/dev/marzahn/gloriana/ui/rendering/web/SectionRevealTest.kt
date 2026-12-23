package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SectionRevealTest {
  @Test
  fun `two snapshots wait until registration is sealed and both are prepared then reveal together`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    var published = 0
    val generation = reveal.begin { published++ }!!
    val first = generation.joinSnapshot()
    val second = generation.joinSnapshot()
    val revealed = mutableListOf<String>()

    launch(start = CoroutineStart.UNDISPATCHED) {
      first.awaitReveal { assertEquals(RevealOutcome.Publish, it) }
      revealed += "first"
    }
    testScheduler.runCurrent()
    assertEquals(emptyList(), revealed)
    assertEquals(0, published)

    reveal.seal(generation)
    testScheduler.runCurrent()
    assertEquals(emptyList(), revealed)
    assertEquals(0, published)

    launch(start = CoroutineStart.UNDISPATCHED) {
      second.awaitReveal { assertEquals(RevealOutcome.Publish, it) }
      revealed += "second"
    }
    testScheduler.runCurrent()

    assertEquals(setOf("first", "second"), revealed.toSet())
    assertEquals(1, published)
  }

  @Test
  fun `a live page waits for sealed registration and pending snapshots before releasing them together`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    var published = 0
    val generation = reveal.begin { published++ }!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var snapshotsReady = false
    var snapshotRevealed = false

    launch(start = CoroutineStart.UNDISPATCHED) {
      assertEquals(RevealOutcome.Publish, live.awaitSnapshotsReady())
      snapshotsReady = true
    }
    reveal.seal(generation)
    testScheduler.runCurrent()
    assertFalse(snapshotsReady)

    launch(start = CoroutineStart.UNDISPATCHED) {
      snapshot.awaitReveal { assertEquals(RevealOutcome.Publish, it) }
      snapshotRevealed = true
    }
    testScheduler.runCurrent()
    assertTrue(snapshotsReady)
    assertFalse(snapshotRevealed)
    assertEquals(0, published)

    live.release()
    testScheduler.runCurrent()
    assertTrue(snapshotRevealed)
    assertEquals(1, published)
  }

  @Test
  fun `live release invokes waiting snapshot reveal callbacks synchronously before coroutine resumption`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    val order = mutableListOf<String>()
    val generation = reveal.begin { order += "publish" }!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var resumed = false

    launch(start = CoroutineStart.UNDISPATCHED) {
      snapshot.awaitReveal { outcome ->
        assertEquals(RevealOutcome.Publish, outcome)
        order += "snapshot-callback"
      }
      resumed = true
    }
    reveal.seal(generation)
    testScheduler.runCurrent()
    assertEquals(emptyList(), order)

    live.release()
    assertEquals(listOf("publish", "snapshot-callback"), order)
    assertFalse(resumed)

    testScheduler.runCurrent()
    assertTrue(resumed)
  }

  @Test
  fun `cancelling a waiting snapshot drops its synchronous reveal callback`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    val generation = reveal.begin()!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var callbackCalls = 0

    val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
      snapshot.awaitReveal { callbackCalls++ }
    }
    reveal.seal(generation)
    testScheduler.runCurrent()

    waiter.cancel()
    testScheduler.runCurrent()

    live.release()
    testScheduler.runCurrent()
    assertEquals(0, callbackCalls)
  }

  @Test
  fun `cancelling a waiting snapshot drops its synchronous reveal callback before dispatch`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    val generation = reveal.begin()!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var callbackCalls = 0

    val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
      snapshot.awaitReveal { callbackCalls++ }
    }
    reveal.seal(generation)
    testScheduler.runCurrent()

    waiter.cancel()
    live.release()
    testScheduler.runCurrent()
    assertEquals(0, callbackCalls)
  }

  @Test
  fun `cancelling a live claim when the live row leaves unblocks waiting snapshots`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    val generation = reveal.begin()!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var snapshotRevealed = false

    launch(start = CoroutineStart.UNDISPATCHED) {
      snapshot.awaitReveal { assertEquals(RevealOutcome.Publish, it) }
      snapshotRevealed = true
    }
    reveal.seal(generation)
    testScheduler.runCurrent()
    assertFalse(snapshotRevealed)

    live.cancel()
    testScheduler.runCurrent()
    assertTrue(snapshotRevealed)
  }

  @Test
  fun `a second choices update supersedes the first generation as a unit`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    var firstPublished = false
    var secondPublished = false
    val firstGen = reveal.begin { firstPublished = true }!!
    val firstLive = firstGen.claimLive()
    val firstSnap = firstGen.joinSnapshot()
    var firstOutcome: RevealOutcome? = null

    launch(start = CoroutineStart.UNDISPATCHED) { firstSnap.awaitReveal { firstOutcome = it } }
    reveal.seal(firstGen)
    testScheduler.runCurrent()

    val secondGen = reveal.begin { secondPublished = true }!!
    val secondSnap = secondGen.joinSnapshot()
    var secondOutcome: RevealOutcome? = null
    launch(start = CoroutineStart.UNDISPATCHED) { secondSnap.awaitReveal { secondOutcome = it } }
    testScheduler.runCurrent()

    assertEquals(RevealOutcome.Superseded, firstOutcome)
    assertFalse(firstPublished)
    assertNull(secondOutcome)

    firstLive.release()
    testScheduler.runCurrent()
    assertNull(secondOutcome)
    assertFalse(secondPublished)

    reveal.seal(secondGen)
    testScheduler.runCurrent()
    assertEquals(RevealOutcome.Publish, secondOutcome)
    assertTrue(secondPublished)
  }

  @Test
  fun `a single generation timeout releases fast snapshots and lets late snapshots complete without waiting`() =
    runTest {
    val reveal = SectionReveal(scope = backgroundScope, timeout = 2_000.milliseconds)
    var published = 0
    val generation = reveal.begin { published++ }!!
    val fast = generation.joinSnapshot()
    val slow = generation.joinSnapshot()
    var fastOutcome: RevealOutcome? = null

    launch(start = CoroutineStart.UNDISPATCHED) { fast.awaitReveal { fastOutcome = it } }
    reveal.seal(generation)
    testScheduler.runCurrent()

    advanceTimeBy(1_999.milliseconds)
    testScheduler.runCurrent()
    assertNull(fastOutcome)
    assertEquals(0, published)

    advanceTimeBy(1.milliseconds)
    testScheduler.runCurrent()
    assertEquals(RevealOutcome.TimedOut, fastOutcome)
    assertEquals(1, published)
    var slowOutcome: RevealOutcome? = null
    slow.awaitReveal { slowOutcome = it }
    assertEquals(RevealOutcome.TimedOut, slowOutcome)
  }

  @Test
  fun `a timeout expiring on another thread during a release leaves that release to finish the reveal`() = runTest {
    val timerClock = TestCoroutineScheduler()
    val reveal = SectionReveal(
      scope = backgroundScope,
      timeout = 2_000.milliseconds,
      timerContext = timerClock + StandardTestDispatcher(timerClock),
    )
    val publishingThreads = mutableListOf<Thread>()
    val outcomes = mutableListOf<RevealOutcome>()
    val generation = reveal.begin { publishingThreads += Thread.currentThread() }!!
    val live = generation.claimLive()
    val first = generation.joinSnapshot()
    val last = generation.joinSnapshot()

    launch(start = CoroutineStart.UNDISPATCHED) { first.awaitReveal { outcomes += it } }
    launch(UnconfinedTestDispatcher(testScheduler)) {
      live.awaitSnapshotsReady()
      thread {
        timerClock.advanceTimeBy(2_000.milliseconds)
        timerClock.runCurrent()
      }.join()
      live.release()
    }
    reveal.seal(generation)
    testScheduler.runCurrent()

    launch(start = CoroutineStart.UNDISPATCHED) { last.awaitReveal { outcomes += it } }
    testScheduler.runCurrent()

    assertEquals(listOf(RevealOutcome.Publish, RevealOutcome.Publish), outcomes)
    assertEquals(listOf(Thread.currentThread()), publishingThreads)
  }

  @Test
  fun `immediate reveal publishes immediately without creating a generation`() {
    var published = false
    assertNull(SectionReveal.Immediate.begin { published = true })
    assertTrue(published)
  }
}
