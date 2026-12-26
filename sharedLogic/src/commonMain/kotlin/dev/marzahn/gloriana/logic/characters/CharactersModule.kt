package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetReferences
import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetReferences
import dev.marzahn.gloriana.logic.characters.storage.CharacterChildRows
import dev.marzahn.gloriana.logic.characters.storage.CharacterRemoval
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.characters.storage.KeptLorebookRows
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.core.module.Module
import org.koin.core.module.dsl.createdAtStart
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

internal expect val cardFilesModule: Module

val charactersModule = module {
  includes(cardFilesModule)
  single { get<GlorianaDatabase>().characterDao() }
  single { get<GlorianaDatabase>().characterChildDao() }
  singleOf(::CharacterAssetReferences) bind AssetReferences::class
  singleOf(::CharacterChildRows)
  singleOf(::KeptLorebookRows)
  singleOf(::CharacterWrites)
  singleOf(::CharacterRemoval)
  singleOf(::KeptLorebooks)
  singleOf(::KeptLorebooksAtStart) { createdAtStart() }
  singleOf(::CardMatches)
  single { CardSaver(get(), get()) }
  single { CharacterCardImporter(get(), get(), get(), get(), get()) }
  single { CharacterRepository(get(), get(), get(), get(), get()) }
  singleOf(::CharacterSaves)
  singleOf(::CharacterLookup)
  singleOf(::CharacterDeletes)
}
