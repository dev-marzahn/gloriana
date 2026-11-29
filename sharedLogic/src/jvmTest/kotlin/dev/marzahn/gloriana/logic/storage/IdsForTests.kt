package dev.marzahn.gloriana.logic.storage

import kotlin.time.Instant
import kotlin.uuid.Uuid

internal fun idCreatedAt(at: Instant): Uuid = UuidV7IdFactory.newId().toLongs { high, low ->
  val time = at.toEpochMilliseconds() shl UUID_V7_RANDOM_BITS_IN_HIGH_HALF
  Uuid.fromLongs(time or (high and UUID_V7_HIGH_HALF_BELOW_TIME), low)
}
