package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

interface ConnectionChoice {
  suspend fun onConnectionDeleted(deletedId: Uuid, fallback: Uuid?)
}
