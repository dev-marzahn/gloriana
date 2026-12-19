package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    )
    launch(start = CoroutineStart.UNDISPATCHED) { taps.applyChoices(mapOf("notebook" to false)) }
    taps.start(Offset.Zero, 0L)
    taps.finish(Offset.Zero, 30L)
    displayed = "1|0|status"
    update.complete(null)
    assertEquals("status" to true, saved.await())
  }

  @Test
  fun `releasing an open section after its sample returned hands back how far the page closes in device pixels`() =
    runTest {
      val taps = tapsSampling(this) { "1|120.5|notebook" }

      taps.start(Offset.Zero, 0L)

      assertEquals(241, taps.finish(Offset.Zero, 100L)?.closingShrinkPx())
    }

  @Test
  fun `releasing a closed section is a tap that closes nothing`() = runTest {
    val opening = tapsSampling(this) { "0|0|notebook" }

    opening.start(Offset.Zero, 0L)

    assertNull(assertNotNull(opening.finish(Offset.Zero, 100L)).closingShrinkPx())
  }

  @Test
  fun `a tap released before its sample returns learns its section once the sample answers`() = runTest {
    val unanswered = CompletableDeferred<String?>()
    val pending = tapsSampling(this) { unanswered.await() }
    pending.start(Offset.Zero, 0L)
    val tap = assertNotNull(pending.finish(Offset.Zero, 100L))
    var heard = false
    tap.whenDecided { heard = true }

    val undecided = !tap.decided && tap.closingShrinkPx() == null
    unanswered.complete("1|50|notebook")
    testScheduler.advanceUntilIdle()

    assertTrue(undecided)
    assertTrue(heard)
    assertEquals(100, tap.closingShrinkPx())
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
  fun `a sample reads as the section, whether it was open, and its closing shrink`() {
    val open = SectionHit.parse("1|40|notes|more")
    val closed = SectionHit.parse("0|0|status")

    assertEquals("notes|more", open?.id)
    assertEquals(80, open?.closingShrinkPx(density = 2f))
    assertEquals(false, closed?.open)
    assertNull(closed?.closingShrinkPx(density = 2f))
    assertNull(SectionHit.parse(""))
    assertNull(SectionHit.parse("x|0|status"))
  }

  private fun tapsSampling(scope: CoroutineScope, sample: suspend () -> String?) = SectionTaps(
    scope, 2f, 8f, 500L,
    evaluate = { sample() },
    repeatChoice = { _, _ -> false },
    toggles = SectionToggles.of(motion = null),
  )
}
