package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WhileItRunsTest {
  @Test
  fun `work that never finishes is cancelled when the process ends`() = runTest {
    val process = Job()
    val endlessWork = CompletableDeferred<String>()
    var cancelled = false
    val result = async {
      process.whileItRuns(onceEnded = "ended") {
        try {
          endlessWork.await()
        } finally {
          cancelled = true
        }
      }
    }
    runCurrent()

    process.complete()

    assertEquals("ended", result.await())
    assertTrue(cancelled)
  }

  @Test
  fun `work that finishes gives its own result while the process still runs`() = runTest {
    val process = Job()

    val result = process.whileItRuns(onceEnded = "ended") { "finished" }

    assertEquals("finished", result)
    assertTrue(process.isActive)
  }
}
