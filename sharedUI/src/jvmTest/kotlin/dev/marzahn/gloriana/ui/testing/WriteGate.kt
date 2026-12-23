package dev.marzahn.gloriana.ui.testing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.awt.EventQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Instant

class WriteGate(
  private val clock: Clock = Clock.System,
  private val realTime: CoroutineDispatcher = Dispatchers.Default,
) : Clock {
  @Volatile
  private var held: CountDownLatch? = null

  @Volatile
  private var holder: Thread? = null

  @Volatile
  private var caughtSignal = CompletableDeferred<Unit>()
  private val caught = AtomicInteger()

  val writesCaught: Int get() = caught.get()

  suspend fun awaitCaught() = withContext(realTime) {
    withTimeout(CAUGHT_WAIT_MILLIS) { caughtSignal.await() }
  }

  fun hold() {
    caught.set(0)
    caughtSignal = CompletableDeferred()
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
      caughtSignal.complete(Unit)
      latch.await()
    }
    return clock.now()
  }

  private companion object {
    const val CAUGHT_WAIT_MILLIS = 10_000L
  }
}
