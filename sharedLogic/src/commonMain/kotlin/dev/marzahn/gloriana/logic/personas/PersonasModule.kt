package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.assets.AssetReferences
import dev.marzahn.gloriana.logic.personas.storage.DefaultPersona
import dev.marzahn.gloriana.logic.personas.storage.PersonaAssetReferences
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.dsl.bind
import org.koin.dsl.module

val personasModule = module {
  single { get<GlorianaDatabase>().personaDao() }
  single { PersonaAssetReferences(get()) } bind AssetReferences::class
  single { PersonaWrites(get(), get(), get(), get(), get(), get(), get(), get()) }
  single { DefaultPersona(get(), get(), get(), get(), get()) }
  single { PersonaRepository(get(), get(), get(), get(), get()) }
  single { PersonaPrompts(get()) }
  single { PersonaLookup(get(), get()) }
  single { PersonaImport(get(), get(), get(), get(), get()) }
  single { PersonaSearch(get(), get()) }
}
