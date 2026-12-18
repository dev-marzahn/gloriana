package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FrameSignalsTest {
  @Test
  fun retriesWithAFreshSnapshotAfterAdvancingTheClock() = runComposeUiTest {
    val start = mainClock.currentTime
    var reads = 0
    val result = awaitSignal("next frame", { ++reads to mainClock.currentTime }) { it.second > start }
    assertEquals(2, result.first)
  }

  @Test
  fun namesTheMissingSignalAfterTheSnapshotLimit() = runComposeUiTest {
    var reads = 0
    val failure = assertFailsWith<IllegalStateException> {
      awaitSignal("saved favourite", { ++reads }) { false }
    }
    assertEquals(625, reads)
    assertEquals("Still waiting after 625 snapshots: saved favourite", failure.message)
  }

  @Test
  fun storedValueWaitsForQueuedWorkerBeforeSpendingFrames() = runComposeUiTest {
    runBlocking {
      val query = async { withContext(Dispatchers.Default) { "stored" } }
      val start = mainClock.currentTime
      val result = awaitSignal("stored value", { query.await() }) { it == "stored" }
      assertEquals("stored", result)
      assertEquals(start, mainClock.currentTime)
    }
  }
}
