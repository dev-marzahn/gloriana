package dev.marzahn.gloriana.logic.settings

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val lastTabModule: Module

val settingsModule = module {
  includes(lastTabModule)
  single { LibrarySettings(get(), get()) }
  single { Appearances(get()) }
  single { StartTabs(get(), get(), get()) }
  single { JavaScriptLevels(get()) }
}
