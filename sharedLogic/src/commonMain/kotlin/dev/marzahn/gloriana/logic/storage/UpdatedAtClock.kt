package dev.marzahn.gloriana.logic.storage

import kotlin.time.Clock

internal const val BUMPED_UPDATED_AT = "MAX(:now, updatedAt + 1)"

internal const val UPDATED_AT_BUMPED_TO_NOW = "updatedAt = $BUMPED_UPDATED_AT"

class UpdatedAtClock(private val clock: Clock = Clock.System) {
  fun now(): Long = clock.now().toEpochMilliseconds()

  fun updatedAt(previous: Long?, now: Long = now()): Long = if (previous == null) now else maxOf(now, previous + 1)
}
