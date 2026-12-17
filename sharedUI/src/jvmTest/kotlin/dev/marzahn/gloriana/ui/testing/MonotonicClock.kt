package dev.marzahn.gloriana.ui.testing

import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Instant

class MonotonicClock(private val delegate: Clock = Clock.System) : Clock {
  private val lastEpochMillis = AtomicLong(Long.MIN_VALUE)

  override fun now(): Instant {
    val candidate = delegate.now().toEpochMilliseconds()
    val next = lastEpochMillis.updateAndGet { previous ->
      if (candidate > previous) candidate else previous + 1L
    }
    return Instant.fromEpochMilliseconds(next)
  }
}
