package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetReferences
import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetReferences
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal expect val cardFilesModule: Module

val charactersModule = module {
  includes(cardFilesModule)
  single { get<GlorianaDatabase>().characterDao() }
  single { get<GlorianaDatabase>().characterChildDao() }
  single { CharacterAssetReferences(get()) } bind AssetReferences::class
  single { CharacterWrites(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { KeptLorebooks(get(), get(), get()) }
  single(createdAtStart = true) { KeptLorebooksAtStart(get(), get(), get()) }
  single { CharacterRepository(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { CharacterSaves(get(), get(), get()) }
  single { CharacterLookup(get(), get()) }
  single { CharacterDeletes(get(), get(), get(), get(), get()) }
}
