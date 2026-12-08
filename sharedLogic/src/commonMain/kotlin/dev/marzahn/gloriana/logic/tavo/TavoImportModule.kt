package dev.marzahn.gloriana.logic.tavo

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val tavoArchiveModule: Module

val tavoImportModule = module {
  includes(tavoArchiveModule)
  single { TavoBackupImporter(get(), get()) }
  single { TavoBackupImports(get(), get(), get()) }
}
