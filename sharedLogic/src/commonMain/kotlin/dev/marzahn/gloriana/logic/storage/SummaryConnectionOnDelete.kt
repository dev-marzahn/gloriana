package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface SummaryConnectionOnDelete {
  suspend fun onConnectionDeleted(deletedId: Uuid, fallback: Uuid?)
}
