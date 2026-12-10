package dev.marzahn.gloriana.logic.tavo

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val tavoArchiveModule: Module

val tavoImportModule = module {
  includes(tavoArchiveModule)
  single { TavoLibraryStores(get(), get(), get(), get(), get(), get(), get()) }
  single { TavoChatImporter(get(), get()) }
  single { TavoDatabaseImporter(get(), get(), get()) }
  single { TavoBackupImporter(get(), get(), get(), get()) }
  single { TavoBackupImports(get(), get(), get()) }
}
