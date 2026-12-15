package dev.marzahn.gloriana.logic.search

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.dsl.module

internal val searchModule = module {
  single { get<GlorianaDatabase>().searchDao() }
  single { LibrarySearch(get(), get()) }
  single { ChatSearch(get(), get()) }
}
