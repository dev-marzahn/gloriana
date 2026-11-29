package dev.marzahn.gloriana.logic.storage

import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

class DatabaseOpenedAtStart(database: GlorianaDatabase, scope: ApplicationScope) {
  val opened: Deferred<Unit> = scope.async { database.useWriterConnection { } }
}
