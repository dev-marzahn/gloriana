package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaSaveResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

enum class NameProblem { Empty, StorageFull, NotSaved }

class DefaultPersonaName(
  private val personas: PersonaRepository,
  private val lookup: PersonaLookup,
  private val scope: ApplicationScope,
) {
  @OptIn(ExperimentalCoroutinesApi::class)
  val current: Flow<String?> = lookup.default()
    .flatMapLatest { id -> id?.let(personas::persona) ?: flowOf(null) }
    .map { it?.fields?.name }

  suspend fun rename(typed: String): NameProblem? {
    val name = typed.trim()
    if (name.isEmpty()) return NameProblem.Empty
    return scope.async { failingAs(NameProblem.NotSaved) { write(name) } }.await()
  }

  private suspend fun write(name: String): NameProblem? {
    val persona = lookup.default().first()?.let { personas.persona(it).first() }
    return when {
      persona == null -> NameProblem.NotSaved
      persona.fields.name == name -> null
      else -> personas.update(persona.id, persona.fields.copy(name = name)).problem
    }
  }
}

private val PersonaSaveResult.problem: NameProblem?
  get() = when (this) {
    is PersonaSaveResult.Saved -> null
    PersonaSaveResult.EmptyName -> NameProblem.Empty
    PersonaSaveResult.StorageFull -> NameProblem.StorageFull
    PersonaSaveResult.Gone, PersonaSaveResult.Failed -> NameProblem.NotSaved
  }
