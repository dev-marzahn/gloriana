package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

class KeptLorebooksAtStart internal constructor(
  lorebooks: KeptLorebooks,
  database: DatabaseOpenedAtStart,
  scope: ApplicationScope,
) {
  init {
    scope.launch {
      database.opened.await()
      lorebooks.attachAll()
    }
  }
}

internal class KeptLorebooks(
  private val dao: CharacterDao,
  private val writes: CharacterWrites,
  private val log: ProblemLog,
) {
  suspend fun attachAll() {
    dao.idsMaybeHoldingEmbeddedLorebook().forEach { id -> log.unlessAttached(id) { writes.attachKeptLorebook(id) } }
  }
}

private suspend fun ProblemLog.unlessAttached(id: Uuid, attach: suspend () -> Unit) =
  failingAs({ record("Character $id's kept Lorebook was not attached; the next start tries again", it) }) { attach() }
