package dev.marzahn.gloriana.logic.tasks

import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private class RecordingKeepAlive : KeepAlive {
  val events = mutableListOf<String>()
  val sessions = mutableListOf<Pair<Flow<BackgroundNotice?>, KeepAliveLosses>>()
  var wakeHolds = 0
  var failsToStart = false

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    events += "start"
    check(!failsToStart) { "The keep-alive could not start" }
    sessions += shown to losses
  }

  override fun stop() {
    events += "stop"
  }

  override fun holdWhileRunning(): TaskHold {
    wakeHolds++
    return TaskHold { wakeHolds-- }
  }
}

private fun replyIn(chat: Uuid = Uuid.random()): StateFlow<TaskNotice> = MutableStateFlow(TaskNotice.Reply(chat))

@OptIn(ExperimentalCoroutinesApi::class)
class TaskRunnerTest {
  private val dispatcher = StandardTestDispatcher()
  private val scope = ApplicationScope(dispatcher) { throw it }
  private val keepAlive = RecordingKeepAlive()
  private val runner = TaskRunner(scope, keepAlive)

  @AfterTest
  fun stop() = scope.cancel()

  private fun TaskRunner.launchUntil(
    release: CompletableDeferred<Unit>,
    notice: StateFlow<TaskNotice> = replyIn(),
    onBackgroundTimeOut: suspend () -> Unit = {},
  ) = launch(notice, onBackgroundTimeOut) { release.await() }

  @Test
  fun `a task outlives the screen that started it`() = runTest(dispatcher) {
    val screen = CoroutineScope(Job())
    val release = CompletableDeferred<Unit>()
    var finished = false
    screen.launch { runner.launch(replyIn(),{}) { release.await().also { finished = true } } }.join()
    advanceUntilIdle()
    screen.cancel()
    release.complete(Unit)
    advanceUntilIdle()
    assertEquals(true, finished)
  }

  @Test
  fun `the process is held from the first task until the last one ends`() = runTest(dispatcher) {
    val first = CompletableDeferred<Unit>()
    val second = CompletableDeferred<Unit>()
    runner.launchUntil(first)
    runner.launchUntil(second)
    advanceUntilIdle()
    assertEquals(listOf("start"), keepAlive.events)
    assertEquals(ProcessHold.Held, runner.processHold.value)
    assertEquals(2, keepAlive.wakeHolds)
    first.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("start"), keepAlive.events)
    assertEquals(1, keepAlive.wakeHolds)
    second.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop"), keepAlive.events)
    assertEquals(ProcessHold.Released, runner.processHold.value)
    assertEquals(0, keepAlive.wakeHolds)
  }

  @Test
  fun `a started task is remembered after it ends`() = runTest(dispatcher) {
    assertEquals(false, runner.anyTaskStarted.value)
    runner.launch(replyIn(), {}) {}
    advanceUntilIdle()
    assertEquals(true, runner.anyTaskStarted.value)
    assertEquals(ProcessHold.Released, runner.processHold.value)
  }

  @Test
  fun `the notice shown sums up every running task and follows them as they end`() = runTest(dispatcher) {
    val oren = Uuid.random()
    val wren = Uuid.random()
    val first = CompletableDeferred<Unit>()
    val second = CompletableDeferred<Unit>()
    val import = MutableStateFlow(TaskNotice.Import(1, TaskProgress(0, 3), needsAnswer = false))
    val third = CompletableDeferred<Unit>()
    runner.launchUntil(first, replyIn(oren))
    runner.launchUntil(second, replyIn(wren))
    advanceUntilIdle()
    val shown = keepAlive.sessions.single().first
    assertEquals(BackgroundNotice.Replies(chats = 2), shown.first())
    runner.launchUntil(third, import)
    advanceUntilIdle()
    assertEquals(BackgroundNotice.Import(1, TaskProgress(0, 3), replyChats = 2), shown.first())
    import.value = TaskNotice.Import(2, TaskProgress(1, 3), needsAnswer = true)
    assertEquals(BackgroundNotice.ImportNeedsAnswer, shown.first())
    third.complete(Unit)
    first.complete(Unit)
    advanceUntilIdle()
    assertEquals(BackgroundNotice.OneReply(wren), shown.first())
    second.complete(Unit)
  }

  @Test
  fun `a refused start lets the task run on and says so until it ends`() = runTest(dispatcher) {
    val release = CompletableDeferred<Unit>()
    var finished = false
    runner.launch(replyIn(),{}) { release.await().also { finished = true } }
    advanceUntilIdle()
    keepAlive.sessions.single().second.refused()
    advanceUntilIdle()
    assertEquals(ProcessHold.Refused, runner.processHold.value)
    release.complete(Unit)
    advanceUntilIdle()
    assertEquals(true, finished)
    assertEquals(ProcessHold.Released, runner.processHold.value)
  }

  @Test
  fun `a refusal from an earlier hold changes nothing`() = runTest(dispatcher) {
    val first = CompletableDeferred<Unit>().apply { complete(Unit) }
    runner.launchUntil(first)
    advanceUntilIdle()
    val second = CompletableDeferred<Unit>()
    runner.launchUntil(second)
    advanceUntilIdle()
    keepAlive.sessions.first().second.refused()
    advanceUntilIdle()
    assertEquals(ProcessHold.Held, runner.processHold.value)
    second.complete(Unit)
  }

  @Test
  fun `background time running out winds every task down before it releases the process`() = runTest(dispatcher) {
    var cancelled = 0
    repeat(2) { index ->
      runner.launch(replyIn(), { keepAlive.events += "wind down task $index" }) {
        try {
          awaitCancellation()
        } finally {
          cancelled++
        }
      }
    }
    advanceUntilIdle()
    keepAlive.sessions.single().second.backgroundTimeRanOut()
    advanceUntilIdle()
    assertEquals(2, cancelled)
    assertEquals(listOf("start", "wind down task 0", "wind down task 1", "stop"), keepAlive.events)
    assertEquals(ProcessHold.Released, runner.processHold.value)
    assertEquals(0, keepAlive.wakeHolds)
  }

  @Test
  fun `a task that finishes on its own never winds down`() = runTest(dispatcher) {
    var wound = false
    runner.launch(replyIn(),{ wound = true }) { }
    advanceUntilIdle()
    keepAlive.sessions.single().second.backgroundTimeRanOut()
    advanceUntilIdle()
    assertEquals(false, wound)
  }

  @Test
  fun `a task started after background time ran out holds the process again`() = runTest(dispatcher) {
    runner.launch(replyIn(),{}) { awaitCancellation() }
    advanceUntilIdle()
    keepAlive.sessions.single().second.backgroundTimeRanOut()
    val release = CompletableDeferred<Unit>()
    runner.launchUntil(release)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start"), keepAlive.events)
    assertEquals(ProcessHold.Held, runner.processHold.value)
    release.complete(Unit)
  }

  @Test
  fun `a task started while cut-off tasks wind down runs at once on a new hold`() = runTest(dispatcher) {
    val woundDown = CompletableDeferred<Unit>()
    runner.launch(replyIn(), { woundDown.await() }) { awaitCancellation() }
    advanceUntilIdle()
    keepAlive.sessions.single().second.backgroundTimeRanOut()
    advanceUntilIdle()
    assertEquals(ProcessHold.Held, runner.processHold.value)
    val release = CompletableDeferred<Unit>()
    var running = false
    runner.launch(replyIn(), {}) {
      running = true
      release.await()
    }
    advanceUntilIdle()
    assertEquals(true, running)
    assertEquals(listOf("start", "stop", "start"), keepAlive.events)
    woundDown.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start"), keepAlive.events)
    assertEquals(ProcessHold.Held, runner.processHold.value)
    release.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start", "stop"), keepAlive.events)
    assertEquals(ProcessHold.Released, runner.processHold.value)
  }

  @Test
  fun `a task that ends before the cut-off tasks wound down keeps the process held for them`() = runTest(dispatcher) {
    val woundDown = CompletableDeferred<Unit>()
    runner.launch(replyIn(), { woundDown.await() }) { awaitCancellation() }
    advanceUntilIdle()
    keepAlive.sessions.single().second.backgroundTimeRanOut()
    advanceUntilIdle()
    runner.launch(replyIn(), {}) {}
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start"), keepAlive.events)
    assertEquals(ProcessHold.Held, runner.processHold.value)
    assertEquals(1, keepAlive.wakeHolds)
    woundDown.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start", "stop"), keepAlive.events)
    assertEquals(ProcessHold.Released, runner.processHold.value)
    assertEquals(0, keepAlive.wakeHolds)
  }

  @Test
  fun `a keep-alive that fails to start leaves no task running and the process released`() = runTest(dispatcher) {
    val failures = mutableListOf<Throwable>()
    val failing = TaskRunner(ApplicationScope(dispatcher) { failures += it }, keepAlive)
    var worked = false
    keepAlive.failsToStart = true
    val task = failing.launch(replyIn(), {}) { worked = true }
    advanceUntilIdle()
    assertEquals(true, task.isCompleted)
    assertEquals(false, worked)
    assertEquals(1, failures.size)
    assertEquals(listOf("start", "stop"), keepAlive.events)
    assertEquals(ProcessHold.Released, failing.processHold.value)
    assertEquals(0, keepAlive.wakeHolds)
    keepAlive.failsToStart = false
    val release = CompletableDeferred<Unit>()
    failing.launchUntil(release)
    advanceUntilIdle()
    assertEquals(listOf("start", "stop", "start"), keepAlive.events)
    assertEquals(ProcessHold.Held, failing.processHold.value)
    release.complete(Unit)
  }
}
