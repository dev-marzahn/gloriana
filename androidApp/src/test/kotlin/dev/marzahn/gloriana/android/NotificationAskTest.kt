package dev.marzahn.gloriana.android

import dev.marzahn.gloriana.logic.tasks.ProcessHold
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class MemoryFlag(override var asked: Boolean = false) : AskedFlag

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationAskTest {
  @Test
  fun itWaitsForTheFirstTaskThenAsksOnce() = runTest {
    val flag = MemoryFlag()
    val ask = NotificationAsk(flag) { false }
    val hold = MutableStateFlow(ProcessHold.Released)
    var reached = false
    launch {
      ask.awaitFirstTask(hold)
      reached = true
    }
    runCurrent()
    assertFalse(reached)

    hold.value = ProcessHold.Held
    runCurrent()

    assertTrue(reached)
    assertEquals(listOf(true, false), listOf(ask.take(), ask.take()))
    assertTrue(flag.asked)
  }

  @Test
  fun itIsNotDueOnceAskedOrGranted() {
    assertFalse(NotificationAsk(MemoryFlag(asked = true)) { false }.due)
    assertFalse(NotificationAsk(MemoryFlag()) { true }.due)
    assertTrue(NotificationAsk(MemoryFlag()) { false }.due)
  }

  @Test
  fun aPermissionGrantedMeanwhileIsNotAskedForButCountsAsAsked() {
    val flag = MemoryFlag()

    assertFalse(NotificationAsk(flag) { true }.take())
    assertTrue(flag.asked)
  }
}
