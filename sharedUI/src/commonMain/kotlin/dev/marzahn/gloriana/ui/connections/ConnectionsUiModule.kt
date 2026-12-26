package dev.marzahn.gloriana.ui.connections

import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val connectionsUiModule = module {
  single<ConnectionReads>()
}
