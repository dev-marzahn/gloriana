package dev.marzahn.gloriana.logic.library

import dev.marzahn.gloriana.logic.storage.FixtureDatabase

class LibraryCallsRemovalDao(private val database: FixtureDatabase) {
  suspend fun removals(): Int = database.removalDao().count()
}
