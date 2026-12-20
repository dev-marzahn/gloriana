package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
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
      assertEquals(RevealOutcome.Publish, first.awaitReveal())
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
      assertEquals(RevealOutcome.Publish, second.awaitReveal())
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
      assertEquals(RevealOutcome.Publish, snapshot.awaitReveal())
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
  fun `cancelling a live claim when the live row leaves unblocks waiting snapshots`() = runTest {
    val reveal = SectionReveal(scope = backgroundScope)
    val generation = reveal.begin()!!
    val live = generation.claimLive()
    val snapshot = generation.joinSnapshot()
    var snapshotRevealed = false

    launch(start = CoroutineStart.UNDISPATCHED) {
      assertEquals(RevealOutcome.Publish, snapshot.awaitReveal())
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

    launch(start = CoroutineStart.UNDISPATCHED) { firstOutcome = firstSnap.awaitReveal() }
    reveal.seal(firstGen)
    testScheduler.runCurrent()

    val secondGen = reveal.begin { secondPublished = true }!!
    val secondSnap = secondGen.joinSnapshot()
    var secondOutcome: RevealOutcome? = null
    launch(start = CoroutineStart.UNDISPATCHED) { secondOutcome = secondSnap.awaitReveal() }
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

    launch(start = CoroutineStart.UNDISPATCHED) { fastOutcome = fast.awaitReveal() }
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
    assertEquals(RevealOutcome.TimedOut, slow.awaitReveal())
  }

  @Test
  fun `immediate reveal publishes immediately without creating a generation`() {
    var published = false
    assertNull(SectionReveal.Immediate.begin { published = true })
    assertTrue(published)
  }
}
