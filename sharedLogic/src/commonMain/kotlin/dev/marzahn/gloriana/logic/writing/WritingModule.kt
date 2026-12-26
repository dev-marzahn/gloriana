package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.storage.ConnectionChoice
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val writingModule = module {
  singleOf(::WritingSettingsStore) bind ConnectionChoice::class
  singleOf(::WritingRun)
  singleOf(::WritingImprover)
}
