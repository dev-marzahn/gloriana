package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SectionTapsTest {
  @Test
  fun `a pending page update cannot delay sampling until after native activation`() = runTest {
    val update = CompletableDeferred<String?>()
    var displayed = "0|0|status"
    val saved = CompletableDeferred<Pair<String, Boolean>>()
    var first = true
    val taps = SectionTaps(
      this, 1f, 8f, 500L,
      evaluate = {
        if (first) {
          first = false
          update.await()
        } else {
          displayed
        }
      },
      repeatChoice = { id, open ->
        saved.complete(id to !open)
        false
      },
      toggles = SectionToggles.of(motion = null),
      targeting = TapTargeting.UnderThePointer,
    )
    launch(start = CoroutineStart.UNDISPATCHED) { taps.applyChoices(mapOf("notebook" to false)) }
    taps.start(Offset.Zero, 0L)
    taps.finish(Offset.Zero, 30L)
    displayed = "1|0|status"
    update.complete(null)
    assertEquals("status" to true, saved.await())
  }

  @Test
  fun `releasing an open section after its sample returned hands back the closed page's height in device pixels`() =
    runTest {
      val taps = tapsSampling(this) { "1|120.5|notebook" }

      taps.start(Offset.Zero, 0L)

      assertEquals(241, taps.finish(Offset.Zero, 100L)?.closedPagePx())
    }

  @Test
  fun `releasing a closed section is a tap that closes nothing`() = runTest {
    val opening = tapsSampling(this) { "0|0|notebook" }

    opening.start(Offset.Zero, 0L)

    assertNull(assertNotNull(opening.finish(Offset.Zero, 100L)).closedPagePx())
  }

  @Test
  fun `a tap released before its sample returns learns its section once the sample answers`() = runTest {
    val unanswered = CompletableDeferred<String?>()
    val pending = tapsSampling(this) { unanswered.await() }
    pending.start(Offset.Zero, 0L)
    val tap = assertNotNull(pending.finish(Offset.Zero, 100L))
    var heard = false
    tap.whenDecided { heard = true }

    val undecided = !tap.decided && tap.closedPagePx() == null
    unanswered.complete("1|50|notebook")
    testScheduler.advanceUntilIdle()

    assertTrue(undecided)
    assertTrue(heard)
    assertEquals(100, tap.closedPagePx())
  }

  @Test
  fun `a scroll, a long press or a press beside every summary is no tap`() = runTest {
    val scrolled = tapsSampling(this) { "1|120|notebook" }
    val held = tapsSampling(this) { "1|120|notebook" }
    val beside = tapsSampling(this) { "" }

    scrolled.start(Offset.Zero, 0L)
    scrolled.move(Offset(0f, 40f))
    held.start(Offset.Zero, 0L)
    beside.start(Offset.Zero, 0L)

    assertNull(scrolled.finish(Offset(0f, 40f), 100L))
    assertNull(held.finish(Offset.Zero, 600L))
    assertNull(beside.finish(Offset.Zero, 100L))
  }

  @Test
  fun `a press beside every summary that the page still toggles is remembered once the release is drawn`() =
    runTest {
      val drawn = CompletableDeferred<Unit>()
      val answers = ArrayDeque(listOf("", "0|0|status"))
      val remembered = mutableListOf<Pair<String, Boolean>>()
      val taps = SectionTaps(
        this, 2f, 8f, 500L,
        evaluate = { answers.removeFirstOrNull() },
        repeatChoice = { id, open ->
          remembered += id to !open
          false
        },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.RetargetedByThePage { drawn.await() },
      )

      taps.start(Offset.Zero, 0L)
      taps.finish(Offset.Zero, 100L)
      testScheduler.advanceUntilIdle()
      val beforeDrawn = remembered.toList()
      drawn.complete(Unit)
      testScheduler.advanceUntilIdle()

      assertEquals(emptyList(), beforeDrawn)
      assertEquals(listOf("status" to true), remembered)
    }

  @Test
  fun `a key that activates the focused summary is let through only once its section has been read`() = runTest {
    val answer = CompletableDeferred<String?>()
    val remembered = mutableListOf<Pair<String, Boolean>>()
    val taps = SectionTaps(
      this, 2f, 8f, 500L,
      evaluate = { answer.await() },
      repeatChoice = { id, open ->
        remembered += id to !open
        false
      },
      toggles = SectionToggles.of(motion = null),
      targeting = TapTargeting.UnderThePointer,
    )
    var keyDelivered = false

    taps.activateFocused { keyDelivered = true }
    testScheduler.advanceUntilIdle()
    val deliveredBeforeTheRead = keyDelivered
    answer.complete("0|0|status")
    testScheduler.advanceUntilIdle()

    assertFalse(deliveredBeforeTheRead)
    assertTrue(keyDelivered)
    assertEquals(listOf("status" to true), remembered)
  }

  @Test
  fun `keys after an activating key wait with it until its section is read, then reach the page in order`() =
    runTest {
      val answer = CompletableDeferred<String?>()
      val taps = SectionTaps(
        this, 2f, 8f, 500L,
        evaluate = { answer.await() },
        repeatChoice = { _, _ -> false },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.UnderThePointer,
      )
      val delivered = mutableListOf<String>()
      val keys = HeldKeys<String> { delivered += it }
      val enter = SectionRead(taps::activateFocused)

      val passedBefore = keys.hold("tab", readFirst = null)
      keys.hold("enter down", enter)
      keys.hold("enter up", readFirst = null)
      keys.hold("enter down again", enter)
      testScheduler.advanceUntilIdle()
      val deliveredBeforeTheRead = delivered.toList()
      answer.complete("0|0|status")
      testScheduler.advanceUntilIdle()

      assertFalse(passedBefore)
      assertEquals(emptyList(), deliveredBeforeTheRead)
      assertEquals(listOf("enter down", "enter up", "enter down again"), delivered)
    }

  @Test
  fun `a sample reads as the section, whether it was open, and the page's height once it closes`() {
    val open = assertIs<SectionHit.Closing>(SectionHit.parse("1|40|notes|more"))
    val closed = SectionHit.parse("0|0|status")

    assertEquals("notes|more", open.id)
    assertEquals(80, open.closedPagePx(density = 2f))
    assertIs<SectionHit.Opening>(closed)
    assertEquals(false, closed.open)
    assertNull(SectionHit.parse(""))
    assertNull(SectionHit.parse("x|0|status"))
    assertNull(SectionHit.parse("1|tall|status"))
    assertNull(SectionHit.parse("1|0|status"))
  }

  @Test
  fun `the deferred returned by start completes only on that press sample and surfaces null on evaluation error`() =
    runTest {
      val applyGate = CompletableDeferred<String?>()
      val pressGate = CompletableDeferred<String?>()
      var calls = 0
      val taps = SectionTaps(
        this, 1f, 8f, 500L,
        evaluate = {
          when (++calls) {
            1 -> applyGate.await()
            2 -> pressGate.await()
            else -> null
          }
        },
        repeatChoice = { _, _ -> false },
        toggles = SectionToggles.of(motion = null),
        targeting = TapTargeting.UnderThePointer,
      )
      val applyJob = launch(start = CoroutineStart.UNDISPATCHED) {
        taps.applyChoices(mapOf("status" to true))
      }
      val sample = taps.start(Offset.Zero, 0L)
      applyGate.complete("")
      applyJob.join()
      assertFalse(sample.isCompleted)

      pressGate.complete("1|40|status")
      assertEquals("1|40|status", sample.await())

      val failedSample = taps.start(Offset.Zero, 100L)
      assertNull(failedSample.await())
    }

  private fun tapsSampling(scope: CoroutineScope, sample: suspend () -> String?) = SectionTaps(
    scope, 2f, 8f, 500L,
    evaluate = { sample() },
    repeatChoice = { _, _ -> false },
    toggles = SectionToggles.of(motion = null),
    targeting = TapTargeting.UnderThePointer,
  )
}
