package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.RequestConnections
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

internal expect val modelHttpModule: Module

val modelApiModule = module {
  includes(modelHttpModule)
  single { HostCalls(get(), get()) }
  singleOf(::ModelReplies)
  singleOf(::VaultModelApi) bind ModelApi::class
  singleOf(::RequestConnections)
  singleOf(::VaultConnectionProbe) bind ConnectionProbe::class
}
