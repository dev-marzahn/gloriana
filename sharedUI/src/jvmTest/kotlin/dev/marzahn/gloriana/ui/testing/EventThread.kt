package dev.marzahn.gloriana.ui.testing

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal fun <T> onEventThread(block: () -> T): T {
  if (EventQueue.isDispatchThread()) return block()
  var result: Result<T>? = null
  EventQueue.invokeAndWait { result = runCatching(block) }
  return checkNotNull(result).getOrThrow()
}

internal fun becomesTrueOnEventThread(patience: Duration, condition: () -> Boolean): Boolean {
  if (onEventThread(condition)) return true
  val becameTrue = CompletableFuture<Unit>()
  val queue = QueueWithFollowUp {
    runCatching { if (condition()) becameTrue.complete(Unit) }.onFailure(becameTrue::completeExceptionally)
  }
  Toolkit.getDefaultToolkit().systemEventQueue.push(queue)
  return try {
    EventQueue.invokeLater {}
    runBlocking { withTimeout(patience) { becameTrue.await() } }
    true
  } catch (_: TimeoutCancellationException) {
    onEventThread(condition)
  } finally {
    queue.remove()
  }
}

private class QueueWithFollowUp(private val afterEachEvent: () -> Unit) : EventQueue() {
  override fun dispatchEvent(event: AWTEvent) {
    super.dispatchEvent(event)
    afterEachEvent()
  }

  fun remove() = pop()
}
