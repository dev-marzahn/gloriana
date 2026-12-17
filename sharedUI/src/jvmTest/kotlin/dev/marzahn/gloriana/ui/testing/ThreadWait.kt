package dev.marzahn.gloriana.ui.testing

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

fun awaitThreadState(
  thread: Thread,
  expected: Thread.State,
  timeout: Duration = 5.seconds,
): Thread.State {
  val deadline = TimeSource.Monotonic.markNow() + timeout
  while (thread.state != expected && thread.state != Thread.State.TERMINATED && !deadline.hasPassedNow()) {
    Thread.yield()
  }
  return thread.state
}
