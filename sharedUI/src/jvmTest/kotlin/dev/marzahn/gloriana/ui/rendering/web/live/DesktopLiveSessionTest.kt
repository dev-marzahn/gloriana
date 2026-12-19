package dev.marzahn.gloriana.ui.rendering.web.live

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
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
}
