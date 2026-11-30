package dev.marzahn.gloriana.logic.storage

import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal const val UUID_V7_RANDOM_BITS_IN_HIGH_HALF = 16
internal const val UUID_V7_HIGH_HALF_BELOW_TIME = 0xFFFFL

fun interface IdFactory {
  fun newId(): Uuid
}

object UuidV7IdFactory : IdFactory {
  @OptIn(ExperimentalUuidApi::class)
  override fun newId(): Uuid = Uuid.generateV7()
}

internal fun createdAt(id: Uuid): Instant =
  id.toLongs { high, _ -> Instant.fromEpochMilliseconds(high ushr UUID_V7_RANDOM_BITS_IN_HIGH_HALF) }
