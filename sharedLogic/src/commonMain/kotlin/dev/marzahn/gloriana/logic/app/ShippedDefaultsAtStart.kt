package dev.marzahn.gloriana.logic.app

import dev.marzahn.gloriana.logic.personas.storage.DefaultPersona
import dev.marzahn.gloriana.logic.presets.storage.DefaultPreset
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import org.koin.dsl.module

class ShippedDefaultsAtStart internal constructor(
  persona: DefaultPersona,
  preset: DefaultPreset,
  log: ProblemLog,
  database: DatabaseOpenedAtStart,
  scope: ApplicationScope,
) {
  val written: Deferred<Unit> = scope.async {
    database.opened.await()
    log.unlessWritten("Persona", persona.shipped::ensureShipped)
    log.unlessWritten("Preset", preset.shipped::ensureShipped)
  }
}

private suspend fun ProblemLog.unlessWritten(default: String, ensure: suspend () -> Unit) =
  failingAs({ record("The shipped default $default could not be written; the next start tries again", it) }) {
    ensure()
  }

val shippedDefaultsModule = module {
  single(createdAtStart = true) { ShippedDefaultsAtStart(get(), get(), get(), get(), get()) }
}
