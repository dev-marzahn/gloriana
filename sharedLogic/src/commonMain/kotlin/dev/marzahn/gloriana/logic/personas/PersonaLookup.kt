package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.personas.storage.DefaultPersona
import dev.marzahn.gloriana.logic.personas.storage.PersonaDao
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

class PersonaLookup internal constructor(private val dao: PersonaDao, private val persona: DefaultPersona) {
  suspend fun exists(id: Uuid): Boolean = dao.exists(id)

  fun default(): Flow<Uuid?> = persona.shipped.observeUnsetUntilShipped()
}
