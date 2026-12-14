package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionStore
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.janitor.signin.NoOpJanitorWebStorage
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal expect val janitorPlatformModule: Module

internal val janitorModule: Module = module {
  includes(janitorPlatformModule)
  single<JanitorWebStorage> { NoOpJanitorWebStorage }
  single { JanitorSessionStore(get()) } bind JanitorSessionProvider::class
  single { JanitorSessionCoordinator(get(), get(), get()) }
  single { JanitorClient(get(), get(), get(), get(), get(), get()) }
}
