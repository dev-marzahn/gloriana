package dev.marzahn.gloriana.logic.library

import dev.marzahn.gloriana.logic.storage.FixtureDatabase

class LibraryCallsChatDao(private val database: FixtureDatabase) {
  suspend fun titles(): List<String> = database.chatDao().all().map { it.title }
}
