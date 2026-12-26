package dev.marzahn.gloriana.ui.testing

fun awaitStateOrEnd(thread: Thread, expected: Thread.State): Thread.State {
  while (!Thread.interrupted()) {
    val state = thread.state
    if (state == expected || state == Thread.State.TERMINATED) return state
    Thread.onSpinWait()
  }
  throw InterruptedException("${thread.name} is ${thread.state}, not $expected")
}
