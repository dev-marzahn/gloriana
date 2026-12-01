package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

fun interface LogsOfChats {
  suspend fun removeOf(chatIds: Set<Uuid>)
}
