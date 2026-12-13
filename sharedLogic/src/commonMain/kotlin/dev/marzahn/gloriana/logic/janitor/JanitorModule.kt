package dev.marzahn.gloriana.logic.janitor

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val janitorPlatformModule: Module

internal val janitorModule: Module = module {
  includes(janitorPlatformModule)
  single<JanitorSessionProvider> { JanitorSessionProvider { JanitorSessionLookup.SignedOut } }
  single { JanitorClient(get(), get(), get(), get(), get(), get()) }
}
