package dev.marzahn.gloriana.ui.testing

import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

internal fun <T> onEventThread(block: () -> T): T {
  if (EventQueue.isDispatchThread()) return block()
  var result: Result<T>? = null
  EventQueue.invokeAndWait { result = runCatching(block) }
  return checkNotNull(result).getOrThrow()
}

internal fun awaitOnEventThread(what: String, patience: Duration, condition: () -> Boolean) {
  if (onEventThread(condition)) return
  val becameTrue = CompletableFuture<Unit>()
  val queue = QueueWithFollowUp {
    runCatching { if (condition()) becameTrue.complete(Unit) }.onFailure(becameTrue::completeExceptionally)
  }
  Toolkit.getDefaultToolkit().systemEventQueue.push(queue)
  try {
    EventQueue.invokeLater {}
    runBlocking {
      withTimeoutOrNull(patience) { becameTrue.await() } ?: error("Timed out after $patience waiting until $what")
    }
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
