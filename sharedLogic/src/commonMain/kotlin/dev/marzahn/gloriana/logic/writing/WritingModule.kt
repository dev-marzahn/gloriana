package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.storage.ConnectionChoice
import org.koin.dsl.bind
import org.koin.dsl.module

val writingModule = module {
  single { WritingSettingsStore(get(), get(), get()) } bind ConnectionChoice::class
  single { WritingRun(get(), get(), get(), get()) }
  single { WritingImprover(get(), get(), get(), get(), get(), get(), get(), get()) }
}
