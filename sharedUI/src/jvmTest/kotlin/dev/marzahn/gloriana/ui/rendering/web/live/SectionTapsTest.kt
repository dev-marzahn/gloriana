package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SectionTapsTest {
  @Test
  fun `a pending page update cannot delay sampling until after native activation`() = runTest {
    val update = CompletableDeferred<String?>()
    var displayed = "0status"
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
    displayed = "1status"
    update.complete(null)
    assertEquals("status" to true, saved.await())
  }
}
