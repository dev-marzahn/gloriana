package dev.marzahn.gloriana.logic.rendering.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

internal suspend inline fun <R : RenderingStateRow> GlorianaDatabase.upsertByKey(
  ids: IdFactory,
  clock: UpdatedAtClock,
  crossinline find: suspend () -> R?,
  crossinline build: (id: Uuid, updatedAt: Long) -> R,
  crossinline upsert: suspend (R) -> Unit,
): Long = writeTransaction {
  val existing = find()
  val id = existing?.id ?: ids.newId()
  val updatedAt = clock.updatedAt(existing?.updatedAt)
  upsert(build(id, updatedAt))
  updatedAt
}
