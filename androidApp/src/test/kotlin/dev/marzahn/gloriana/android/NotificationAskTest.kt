package dev.marzahn.gloriana.android

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private class MemoryFlag(override var asked: Boolean = false) : AskedFlag

private object IdleKeepAlive : KeepAlive {
  override suspend fun start(opening: BackgroundNotice, shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) = Unit

  override fun stop() = Unit

  override fun holdWhileRunning(): TaskHold = TaskHold {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationAskTest {
  @Test
  fun itWaitsForTheFirstTaskThenAsksOnce() = runTest {
    val flag = MemoryFlag()
    val ask = NotificationAsk(flag) { false }
    val started = MutableStateFlow(false)
    var reached = false
    launch {
      ask.awaitFirstTask(started)
      reached = true
    }
    runCurrent()
    assertFalse(reached)

    started.value = true
    runCurrent()

    assertTrue(reached)
    assertEquals(listOf(true, false), listOf(ask.take(), ask.take()))
    assertTrue(flag.asked)
  }

  @Test
  fun aTaskThatEndsBeforeTheAskLooksStillCounts() = runTest {
    val scope = ApplicationScope(StandardTestDispatcher(testScheduler)) { throw it }
    val tasks = TaskRunner(scope, IdleKeepAlive)
    val ask = NotificationAsk(MemoryFlag()) { false }
    var reached = false
    launch {
      ask.awaitFirstTask(tasks.anyTaskStarted)
      reached = true
    }
    runCurrent()

    tasks.launch(MutableStateFlow(TaskNotice.Reply(Uuid.random())), {}) {}
    advanceUntilIdle()

    assertTrue(reached)
    scope.cancel()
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
