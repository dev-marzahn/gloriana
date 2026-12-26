package dev.marzahn.gloriana.logic.assets

import dev.marzahn.gloriana.logic.app.causeChain

class StorageFullException(cause: Throwable) : RuntimeException(cause)

private val STORAGE_FULL_MESSAGES = listOf(
  "No space left on device",
  "ENOSPC",
  "not enough space on the disk",
  "SQLITE_FULL",
  "database or disk is full",
)

fun Throwable.isStorageFull(): Boolean =
  this is StorageFullException || causeChain().any { error ->
    STORAGE_FULL_MESSAGES.any { error.message.orEmpty().contains(it, ignoreCase = true) }
  }
