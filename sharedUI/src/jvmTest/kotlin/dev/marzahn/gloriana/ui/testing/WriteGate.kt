package dev.marzahn.gloriana.ui.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.awt.EventQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Instant

class WriteGate : Clock {
  @Volatile
  private var held: CountDownLatch? = null

  @Volatile
  private var holder: Thread? = null
  private val caught = AtomicInteger()

  val writesCaught: Int get() = caught.get()

  suspend fun awaitCaught() = withContext(Dispatchers.Default) {
    withTimeout(CAUGHT_WAIT_MILLIS) { while (caught.get() == 0) delay(POLL_MILLIS) }
  }

  fun hold() {
    caught.set(0)
    holder = Thread.currentThread()
    held = CountDownLatch(1)
  }

  fun release() {
    held?.countDown()
    held = null
  }

  override fun now(): Instant {
    held?.let { latch ->
      val thread = Thread.currentThread()
      check(thread != holder && !EventQueue.isDispatchThread()) {
        "a write on the test or UI thread would never be released"
      }
      caught.incrementAndGet()
      latch.await()
    }
    return Clock.System.now()
  }

  private companion object {
    const val CAUGHT_WAIT_MILLIS = 10_000L
    const val POLL_MILLIS = 10L
  }
}
