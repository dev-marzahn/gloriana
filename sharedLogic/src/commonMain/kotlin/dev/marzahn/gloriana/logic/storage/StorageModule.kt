package dev.marzahn.gloriana.logic.storage

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.stopApp
import dev.marzahn.gloriana.logic.regexscripts.storage.regexScriptsStorageModule
import dev.marzahn.gloriana.logic.rendering.storage.renderingStorageModule
import kotlinx.coroutines.cancel
import org.koin.dsl.module
import org.koin.dsl.onClose

val storageModule = module {
  includes(regexScriptsStorageModule, renderingStorageModule)
  single<IdFactory> { UuidV7IdFactory }
  single { UpdatedAtClock() }
  single { ApplicationScope { stopApp(it) } } onClose { it?.cancel() }
  single(createdAtStart = true) { DatabaseOpenedAtStart(get(), get()) }
  single { Tombstones(get(), get()) }
}
