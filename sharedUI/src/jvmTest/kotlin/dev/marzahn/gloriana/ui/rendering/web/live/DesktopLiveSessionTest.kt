package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class DesktopLiveSessionTest {
  private fun tapOn(sample: String?) = SectionTap(CompletableDeferred(sample), density = 1f)

  private suspend fun DesktopLiveSession.drawStill(pageShowsTheToggle: Boolean) =
    drawn(shown = null, resized = false, lastTapShown = showsLastTap { pageShowsTheToggle.toString() })

  @Test
  fun `a still frame drawn before the page shows a tapped section toggled leaves the move unsettled`() = runTest {
    val session = DesktopLiveSession()
    session.tapped(tapOn("1|64|notes"))

    session.drawStill(pageShowsTheToggle = false)
    assertFalse(session.settled)

    session.drawStill(pageShowsTheToggle = true)
    assertTrue(session.settled)
  }

  @Test
  fun `a tap that toggles no section settles on the next still frame`() = runTest {
    val session = DesktopLiveSession()
    session.tapped(tapOn(""))

    session.drawStill(pageShowsTheToggle = false)
    assertTrue(session.settled)
  }

  @Test
  fun `a page that never shows the toggle stops holding the move after a while`() = runTest {
    val clock = TestTimeSource()
    val session = DesktopLiveSession(clock)
    session.tapped(tapOn("0|0|notes"))
    session.drawStill(pageShowsTheToggle = false)
    assertFalse(session.settled)

    clock += 5.seconds
    session.drawStill(pageShowsTheToggle = false)
    assertTrue(session.settled)
  }

  @Test
  fun `coordinated paint stages a delayed resized frame and keeps the old bitmap until commit`() {
    val session = DesktopLiveSession()
    val oldFrame = ImageBitmap(100, 300)
    val resizedFrame = ImageBitmap(100, 120)
    session.loaded(oldFrame)

    val stage = session.beginCoordinatedPaint()
    val beforeApplied = session.appliedStage()
    session.drawn(shown = ImageBitmap(100, 300), resized = false, lastTapShown = true, forStage = beforeApplied)
    assertFalse(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    stage.markApplied()
    session.drawn(shown = ImageBitmap(100, 300), resized = false, lastTapShown = true, forStage = beforeApplied)
    assertFalse(stage.ready.isCompleted)
    session.drawn(shown = null, resized = true, lastTapShown = true, forStage = session.appliedStage())
    assertFalse(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    session.drawn(shown = resizedFrame, resized = false, lastTapShown = true, forStage = session.appliedStage())
    assertTrue(stage.ready.isCompleted)
    assertSame(oldFrame, session.frame)

    session.commitCoordinatedPaint(stage, resizedFrame)
    assertSame(resizedFrame, session.frame)
    assertTrue(session.settled)
  }
}
