package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.importing.keyedLibraryModule
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

internal expect val tavoArchiveModule: Module

val tavoImportModule = module {
  includes(tavoArchiveModule, keyedLibraryModule)
  single { TavoSnapshotReader() }
  singleOf(::TavoCharacters)
  single { TavoChatImporter(get(), get()) }
  singleOf(::TavoDatabaseImporter)
  single { TavoBackupImporter(get(), get(), get(), get()) }
  singleOf(::TavoBackupImports)
}
